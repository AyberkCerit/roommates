package com.roommates.study;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.roommates.common.error.InvalidRequestException;
import com.roommates.common.error.ResourceNotFoundException;
import com.roommates.common.event.RoomEvent;
import com.roommates.common.event.RoomEventType;
import com.roommates.common.event.SessionChanged;
import com.roommates.common.web.PageQuery;
import com.roommates.common.web.PageResponse;
import com.roommates.common.web.SortParser;
import com.roommates.room.Room;
import com.roommates.room.RoomAccess;
import com.roommates.room.RoomType;
import com.roommates.study.dto.StudySessionCreateRequest;
import com.roommates.study.dto.StudySessionPatchRequest;
import com.roommates.study.dto.StudySessionResponse;
import com.roommates.study.dto.StudySessionUpdateRequest;

/** Oturum yazan her işlem önce odayı kilitler; rol ve oturum kilitten sonra okunur. */
@Service
public class StudySessionServiceImpl implements StudySessionService {
    private static final Map<String, String> SIRALAMA_ALANLARI = Map.of(
            "id", "s.id",
            "title", "s.title");

    private final StudySessionRepository oturumDeposu;
    private final StudyTimerRegistry zamanlayicilar;
    private final RoomAccess odaErisimi;
    private final ApplicationEventPublisher olayYayinci;
    private final Clock saat;
    private final int varsayilanCalismaDakikasi;
    private final int varsayilanMolaDakikasi;

    public StudySessionServiceImpl(StudySessionRepository oturumDeposu,
                                   StudyTimerRegistry zamanlayicilar,
                                   RoomAccess odaErisimi,
                                   ApplicationEventPublisher olayYayinci,
                                   Clock saat,
                                   @Value("${roommates.study.default-focus-minutes}") int varsayilanCalismaDakikasi,
                                   @Value("${roommates.study.default-break-minutes}") int varsayilanMolaDakikasi) {
        this.oturumDeposu = oturumDeposu;
        this.zamanlayicilar = zamanlayicilar;
        this.odaErisimi = odaErisimi;
        this.olayYayinci = olayYayinci;
        this.saat = saat;
        this.varsayilanCalismaDakikasi = varsayilanCalismaDakikasi;
        this.varsayilanMolaDakikasi = varsayilanMolaDakikasi;
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<StudySessionResponse> findAll(Long roomId, StudySessionStatus durum, Long userId,
                                                      PageQuery sayfa) {
        if (roomId != null) {
            odaErisimi.requireMember(roomId, userId);
        }
        String siralama = SortParser.toOrderBy(sayfa.sort(), SIRALAMA_ALANLARI, "id,desc");

        List<StudySessionResponse> oturumlar = oturumDeposu.search(roomId, durum, userId, sayfa, siralama).stream()
                .map(this::cevabaCevir)
                .toList();
        return PageResponse.of(oturumlar, sayfa, oturumDeposu.count(roomId, durum, userId));
    }

    @Override
    @Transactional(readOnly = true)
    public StudySessionResponse findById(Long id, Long userId) {
        StudySession oturum = oturumuBul(id);
        odaErisimi.requireMember(oturum.getRoom().getId(), userId);
        return cevabaCevir(oturum);
    }

    @Override
    @Transactional
    public StudySessionResponse create(StudySessionCreateRequest istek, Long userId) {
        Room oda = odaErisimi.lockRoom(istek.roomId());
        odaErisimi.requireModerator(istek.roomId(), userId);
        if (oda.getType() != RoomType.STUDY) {
            throw new InvalidRequestException("Çalışma oturumu yalnız çalışma odasında açılabilir");
        }

        int calismaDakikasi = varsayilanCalismaDakikasi;
        if (istek.focusMinutes() != null) {
            calismaDakikasi = istek.focusMinutes();
        }
        int molaDakikasi = varsayilanMolaDakikasi;
        if (istek.breakMinutes() != null) {
            molaDakikasi = istek.breakMinutes();
        }

        StudySession yeniOturum = new StudySession(istek.title(), calismaDakikasi, molaDakikasi,
                istek.rounds(), oda);
        oturumDeposu.save(yeniOturum);
        oda.touch(Instant.now(saat));
        oturumDegisti(istek.roomId(), yeniOturum.getId());

        return cevabaCevir(yeniOturum);
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public StudySessionResponse update(Long id, StudySessionUpdateRequest istek, Long userId) {
        StudySession oturum = odayiKilitleyipBul(id, userId);

        RoomAccess.requireSameRoom(oturum.getRoom().getId(), istek.roomId());
        StudySessionResponse onceki = cevabaCevir(oturum);
        durumuDegistir(oturum, istek.status());
        oturum.setTitle(istek.title());
        oturum.setFocusMinutes(istek.focusMinutes());
        oturum.setBreakMinutes(istek.breakMinutes());
        oturum.setRounds(istek.rounds());

        return kaydet(onceki, oturum);
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public StudySessionResponse patch(Long id, StudySessionPatchRequest istek, Long userId) {
        StudySession oturum = odayiKilitleyipBul(id, userId);

        if (istek.id() != null) {
            throw new InvalidRequestException("Birincil anahtar (id) PATCH ile değiştirilemez");
        }

        RoomAccess.requireSameRoom(oturum.getRoom().getId(), istek.roomId());
        StudySessionResponse onceki = cevabaCevir(oturum);
        if (istek.status() != null) {
            durumuDegistir(oturum, istek.status());
        }
        if (istek.title() != null) {
            oturum.setTitle(istek.title());
        }
        if (istek.focusMinutes() != null) {
            oturum.setFocusMinutes(istek.focusMinutes());
        }
        if (istek.breakMinutes() != null) {
            oturum.setBreakMinutes(istek.breakMinutes());
        }
        if (istek.rounds() != null) {
            oturum.setRounds(istek.rounds());
        }

        return kaydet(onceki, oturum);
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void delete(Long id, Long userId) {
        StudySession oturum = odayiKilitleyipBul(id, userId);
        Long roomId = oturum.getRoom().getId();
        oturumDeposu.delete(oturum);
        zamanlayicilar.unregister(id);
        oturumDegisti(roomId, id);
    }

    // Aynı değerleri yineleyen güncelleme bir değişiklik değildir; olay yayınlanmaz.
    private StudySessionResponse kaydet(StudySessionResponse onceki, StudySession oturum) {
        StudySessionResponse sonraki = cevabaCevir(oturumDeposu.update(oturum));
        if (!sonraki.equals(onceki)) {
            oturumDegisti(sonraki.roomId(), sonraki.id());
        }
        return sonraki;
    }

    private void oturumDegisti(Long roomId, Long oturumId) {
        olayYayinci.publishEvent(new RoomEvent(RoomEventType.SESSION_CHANGED, roomId, Instant.now(saat),
                new SessionChanged(oturumId, SessionChanged.Kind.STUDY)));
    }

    private void durumuDegistir(StudySession oturum, StudySessionStatus yeniDurum) {
        StudySessionStatus eskiDurum = oturum.getStatus();

        if (!eskiDurum.canTransitionTo(yeniDurum)) {
            throw new InvalidRequestException("Geçersiz durum geçişi: " + eskiDurum + " → " + yeniDurum);
        }
        if (eskiDurum == yeniDurum) {
            return;
        }

        Instant simdi = Instant.now(saat);
        if (eskiDurum == StudySessionStatus.PLANNED && yeniDurum == StudySessionStatus.RUNNING) {
            oturum.setStartedAt(simdi);
            zamanlayicilar.register(oturum.getId(), simdi);
        }
        if (eskiDurum == StudySessionStatus.RUNNING && yeniDurum == StudySessionStatus.FINISHED) {
            zamanlayicilar.unregister(oturum.getId());
        }

        oturum.setStatus(yeniDurum);
        oturum.getRoom().touch(simdi);
    }

    /**
     * Değiştirilecek oturum. Odası yalnız oturumdan öğrenildiği için {@link RoomAccess#lockRoom}'daki istisnaya
     * uyar: çağıran metot READ_COMMITTED ile çalışır ve bundan önce hiçbir şey okumaz.
     */
    private StudySession odayiKilitleyipBul(Long id, Long userId) {
        Long roomId = oturumDeposu.findRoomId(id)
                .orElseThrow(() -> new ResourceNotFoundException("Çalışma oturumu", id));
        odaErisimi.lockRoom(roomId);
        odaErisimi.requireModerator(roomId, userId);
        return oturumuBul(id);
    }

    private StudySession oturumuBul(Long id) {
        Optional<StudySession> bulunan = oturumDeposu.findById(id);
        if (bulunan.isEmpty()) {
            throw new ResourceNotFoundException("Çalışma oturumu", id);
        }
        return bulunan.get();
    }

    private StudySessionResponse cevabaCevir(StudySession oturum) {
        boolean zamanlayiciAktif = zamanlayicilar.isActive(oturum.getId());
        return StudySessionResponse.from(oturum, zamanlayiciAktif);
    }
}
