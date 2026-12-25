package com.roommates.study;

import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.roommates.common.error.ConflictException;
import com.roommates.common.error.ForbiddenOperationException;
import com.roommates.common.error.InvalidRequestException;
import com.roommates.common.error.ResourceNotFoundException;
import com.roommates.common.event.MemberRemoved;
import com.roommates.common.event.ParticipantsChanged;
import com.roommates.common.event.RoomEvent;
import com.roommates.common.event.RoomEventType;
import com.roommates.room.RoomAccess;
import com.roommates.room.RoomRepository;
import com.roommates.study.dto.ParticipantListResponse;
import com.roommates.study.dto.ParticipantResponse;
import com.roommates.user.User;
import com.roommates.user.UserRepository;

/**
 * Bir kullanıcı bütün sistemde en çok bir oturumdadır. Katılımı yazan işlem önce ilgili odaları artan id ile,
 * sonra gerekiyorsa kullanıcıyı kilitler. Katılmak ve ayrılmak oda etkinliği değildir (ODA-08).
 */
@Service
public class ParticipantServiceImpl implements ParticipantService {
    private final StudyParticipantRepository katilimDeposu;
    private final StudySessionRepository oturumDeposu;
    private final RoomRepository odaDeposu;
    private final UserRepository kullaniciDeposu;
    private final RoomAccess odaErisimi;
    private final ApplicationEventPublisher olayYayinci;
    private final Clock saat;

    public ParticipantServiceImpl(StudyParticipantRepository katilimDeposu,
                                  StudySessionRepository oturumDeposu,
                                  RoomRepository odaDeposu,
                                  UserRepository kullaniciDeposu,
                                  RoomAccess odaErisimi,
                                  ApplicationEventPublisher olayYayinci,
                                  Clock saat) {
        this.katilimDeposu = katilimDeposu;
        this.oturumDeposu = oturumDeposu;
        this.odaDeposu = odaDeposu;
        this.kullaniciDeposu = kullaniciDeposu;
        this.odaErisimi = odaErisimi;
        this.olayYayinci = olayYayinci;
        this.saat = saat;
    }

    // Kilitten önceki okumalar sonrakilerin görüntüsünü dondurmamalı (RoomAccess#lockRoom).
    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public JoinResult join(Long sessionId, Long userId) {
        Long roomId = odaNumarasi(sessionId);
        // Başka bir odadaki oturumdan ayrılınacaksa o oda da kilitlenmelidir.
        Set<Long> kilitlenecekler = new TreeSet<>();
        kilitlenecekler.add(roomId);
        katilimDeposu.findActiveRoomId(userId).ifPresent(kilitlenecekler::add);
        for (Long id : kilitlenecekler) {
            if (id.equals(roomId)) {
                odaErisimi.lockRoom(id);
            } else {
                odaDeposu.findByIdForUpdate(id);
            }
        }
        User kullanici = kullaniciDeposu.findByIdForUpdate(userId)
                .orElseThrow(() -> new InvalidRequestException("Giriş yapan kullanıcı bulunamadı"));

        odaErisimi.requireMember(roomId, userId);
        StudySession oturum = oturumuBul(sessionId);
        Instant simdi = Instant.now(saat);
        if (oturum.getStatus() == StudySessionStatus.FINISHED
                || oturum.getStatus() == StudySessionStatus.RUNNING && !simdi.isBefore(oturum.scheduledEnd())) {
            throw new InvalidRequestException("Biten oturuma katılınamaz");
        }

        Optional<StudyParticipant> acik = katilimDeposu.findActiveByUserId(userId);
        if (acik.isPresent()) {
            StudySession eski = acik.get().getSession();
            if (eski.getId().equals(sessionId)) {
                return new JoinResult(ParticipantResponse.from(acik.get()), false);
            }
            Long eskiOda = eski.getRoom().getId();
            // İlk okumadan sonra oluşan bir katılımın odası artık sıraya uygun kilitlenemez.
            if (!kilitlenecekler.contains(eskiOda)) {
                throw new ConflictException("Kullanıcı bu sırada başka bir oturuma katıldı, yeniden deneyin");
            }
            acik.get().leave(simdi);
            katilimcilarDegisti(eskiOda, eski.getId(), userId);
        }

        StudyParticipant yeni = katilimDeposu.save(new StudyParticipant(oturum, kullanici, simdi));
        katilimcilarDegisti(roomId, sessionId, userId);
        return new JoinResult(ParticipantResponse.from(yeni), true);
    }

    @Override
    @Transactional(readOnly = true)
    public ParticipantListResponse findAll(Long sessionId, Long userId) {
        StudySession oturum = oturumuBul(sessionId);
        odaErisimi.requireMember(oturum.getRoom().getId(), userId);

        StudyPhase evre = null;
        if (oturum.getStatus() == StudySessionStatus.RUNNING) {
            evre = StudyClock.phaseAt(oturum.getStartedAt(), oturum.getFocusMinutes(), oturum.getBreakMinutes(),
                    oturum.getRounds(), Instant.now(saat));
        }
        return new ParticipantListResponse(evre, List.copyOf(sonKatilimlar(sessionId).values()));
    }

    @Override
    @Transactional(readOnly = true)
    public ParticipantResponse find(Long sessionId, Long targetId, Long userId) {
        StudySession oturum = oturumuBul(sessionId);
        odaErisimi.requireMember(oturum.getRoom().getId(), userId);

        ParticipantResponse katilimci = sonKatilimlar(sessionId).get(targetId);
        if (katilimci == null) {
            throw new ResourceNotFoundException("Katılımcı", targetId);
        }
        return katilimci;
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void leave(Long sessionId, Long targetId, Long userId) {
        Long roomId = odaNumarasi(sessionId);
        odaErisimi.lockRoom(roomId);
        odaErisimi.requireMember(roomId, userId);
        if (!targetId.equals(userId)) {
            throw new ForbiddenOperationException("Oturumdan yalnız kendiniz ayrılabilirsiniz");
        }
        oturumuBul(sessionId);

        StudyParticipant acik = katilimDeposu.findActiveByUserId(userId)
                .filter(katilim -> katilim.getSession().getId().equals(sessionId))
                .orElseThrow(() -> new ResourceNotFoundException("Katılımcı", userId));
        acik.leave(Instant.now(saat));
        katilimcilarDegisti(roomId, sessionId, userId);
    }

    /**
     * Odadan ayrılan veya çıkarılan üye oturumdan da ayrılır. Yayınlayanın transaction'ında, oda kilidi altında
     * çalışır.
     */
    @EventListener
    public void memberRemoved(RoomEvent olay) {
        if (olay.type() != RoomEventType.MEMBER_REMOVED) {
            return;
        }
        Long userId = ((MemberRemoved) olay.payload()).userId();
        katilimDeposu.findActiveByUserId(userId)
                .filter(katilim -> katilim.getSession().getRoom().getId().equals(olay.roomId()))
                .ifPresent(katilim -> {
                    katilim.leave(Instant.now(saat));
                    katilimcilarDegisti(olay.roomId(), katilim.getSession().getId(), userId);
                });
    }

    /** Kullanıcı numarası → son katılımı; sıra ilk katılıma göredir. */
    private Map<Long, ParticipantResponse> sonKatilimlar(Long sessionId) {
        Map<Long, ParticipantResponse> sonuc = new LinkedHashMap<>();
        for (StudyParticipant katilim : katilimDeposu.findBySessionId(sessionId)) {
            sonuc.put(katilim.getUser().getId(), ParticipantResponse.from(katilim));
        }
        return sonuc;
    }

    private Long odaNumarasi(Long sessionId) {
        return oturumDeposu.findRoomId(sessionId)
                .orElseThrow(() -> new ResourceNotFoundException("Çalışma oturumu", sessionId));
    }

    private StudySession oturumuBul(Long sessionId) {
        return oturumDeposu.findById(sessionId)
                .orElseThrow(() -> new ResourceNotFoundException("Çalışma oturumu", sessionId));
    }

    private void katilimcilarDegisti(Long roomId, Long sessionId, Long userId) {
        olayYayinci.publishEvent(new RoomEvent(RoomEventType.PARTICIPANTS_CHANGED, roomId, Instant.now(saat),
                new ParticipantsChanged(sessionId, userId)));
    }
}
