package com.roommates.interview;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.roommates.common.error.ForbiddenOperationException;
import com.roommates.common.error.InvalidRequestException;
import com.roommates.common.error.ResourceNotFoundException;
import com.roommates.common.event.RoomEvent;
import com.roommates.common.event.RoomEventType;
import com.roommates.common.event.SessionChanged;
import com.roommates.common.time.DatabaseInstants;
import com.roommates.common.web.PageQuery;
import com.roommates.common.web.PageResponse;
import com.roommates.common.web.SortParser;
import com.roommates.interview.dto.InterviewSessionCreateRequest;
import com.roommates.interview.dto.InterviewSessionPatchRequest;
import com.roommates.interview.dto.InterviewSessionResponse;
import com.roommates.interview.dto.InterviewSessionUpdateRequest;
import com.roommates.room.Room;
import com.roommates.room.RoomAccess;
import com.roommates.room.RoomMembership;
import com.roommates.room.RoomMembershipRepository;
import com.roommates.room.RoomType;
import com.roommates.user.User;
import com.roommates.user.UserRepository;

/** Oturum yazan her işlem önce odayı kilitler; üyelikler ve oturum kilitten sonra okunur. */
@Service
public class InterviewSessionServiceImpl implements InterviewSessionService {
    private static final Map<String, String> SIRALAMA_ALANLARI = Map.of(
            "scheduledAt", "i.scheduledAt",
            "id", "i.id");

    private final InterviewSessionRepository mulakatDeposu;
    private final RoomMembershipRepository uyelikDeposu;
    private final UserRepository kullaniciDeposu;
    private final RoomAccess odaErisimi;
    private final ApplicationEventPublisher olayYayinci;
    private final Clock saat;
    private final QuestionProvider teknikSoruSaglayici;
    private final QuestionProvider davranissalSoruSaglayici;

    public InterviewSessionServiceImpl(InterviewSessionRepository mulakatDeposu,
                                       RoomMembershipRepository uyelikDeposu,
                                       UserRepository kullaniciDeposu,
                                       RoomAccess odaErisimi,
                                       ApplicationEventPublisher olayYayinci,
                                       Clock saat,
                                       QuestionProvider technicalQuestionProvider,
                                       @Qualifier("behavioral") @Lazy QuestionProvider behavioralQuestionProvider) {
        this.mulakatDeposu = mulakatDeposu;
        this.uyelikDeposu = uyelikDeposu;
        this.kullaniciDeposu = kullaniciDeposu;
        this.odaErisimi = odaErisimi;
        this.olayYayinci = olayYayinci;
        this.saat = saat;
        this.teknikSoruSaglayici = technicalQuestionProvider;
        this.davranissalSoruSaglayici = behavioralQuestionProvider;
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<InterviewSessionResponse> findAll(Long roomId, InterviewStatus durum, Long userId,
                                                          PageQuery sayfa) {
        if (roomId != null) {
            odaErisimi.requireMember(roomId, userId);
        }
        String siralama = SortParser.toOrderBy(sayfa.sort(), SIRALAMA_ALANLARI, "scheduledAt,desc");

        List<InterviewSessionResponse> mulakatlar = mulakatDeposu
                .search(roomId, durum, userId, sayfa, siralama).stream()
                .map(InterviewSessionResponse::from)
                .toList();
        return PageResponse.of(mulakatlar, sayfa, mulakatDeposu.count(roomId, durum, userId));
    }

    @Override
    @Transactional(readOnly = true)
    public InterviewSessionResponse findById(Long id, Long userId) {
        InterviewSession mulakat = mulakatiBul(id);
        odaErisimi.requireMember(mulakat.getRoom().getId(), userId);
        return InterviewSessionResponse.from(mulakat);
    }

    @Override
    @Transactional
    public InterviewSessionResponse create(InterviewSessionCreateRequest istek, Long userId) {
        Room oda = odaErisimi.lockRoom(istek.roomId());
        odaErisimi.requireMember(istek.roomId(), userId);
        if (oda.getType() != RoomType.INTERVIEW) {
            throw new InvalidRequestException("Mülakat oturumu yalnız mülakat odasında açılabilir");
        }
        ayniKisiOlamaz(istek.interviewerId(), istek.candidateId());
        User mulakatci = odaUyesiniBul(oda, istek.interviewerId());
        User aday = odaUyesiniBul(oda, istek.candidateId());

        String soru = soruSec(istek.category(), istek.topic(), null);

        InterviewSession yeniMulakat = new InterviewSession(istek.topic(), istek.category(), soru,
                InterviewStatus.SCHEDULED, DatabaseInstants.toStorable(istek.scheduledAt(), "scheduledAt"),
                oda, mulakatci, aday);
        mulakatDeposu.save(yeniMulakat);
        oda.touch(Instant.now(saat));
        oturumDegisti(istek.roomId(), yeniMulakat.getId());

        return InterviewSessionResponse.from(yeniMulakat);
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public InterviewSessionResponse update(Long id, InterviewSessionUpdateRequest istek, Long userId) {
        InterviewSession mulakat = odayiKilitleyipBul(id, userId);
        // PUT bütün alanları gönderen bir PATCH'tir; kurallar tek yerdedir.
        return degistir(mulakat, new InterviewSessionPatchRequest(null, istek.roomId(), istek.interviewerId(),
                istek.candidateId(), istek.topic(), istek.category(), istek.questionRound1(), istek.status(),
                istek.scheduledAt()), userId);
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public InterviewSessionResponse patch(Long id, InterviewSessionPatchRequest istek, Long userId) {
        InterviewSession mulakat = odayiKilitleyipBul(id, userId);
        return degistir(mulakat, istek, userId);
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void delete(Long id, Long userId) {
        InterviewSession mulakat = odayiKilitleyipBul(id, userId);
        if (mulakat.getStatus() == InterviewStatus.COMPLETED) {
            throw new InvalidRequestException("Tamamlanmış mülakat silinemez");
        }
        Long roomId = mulakat.getRoom().getId();
        mulakatDeposu.delete(mulakat);
        oturumDegisti(roomId, id);
    }

    /** Gönderilmeyen alan {@code null}'dır. Önce bütün yetki (403), sonra iş kuralları (400) denetlenir. */
    private InterviewSessionResponse degistir(InterviewSession mulakat, InterviewSessionPatchRequest istek,
                                              Long userId) {
        InterviewSessionResponse onceki = InterviewSessionResponse.from(mulakat);
        InterviewStatus durum = mulakat.getStatus();
        Long mulakatciId = istek.interviewerId() == null ? onceki.interviewerId() : istek.interviewerId();
        Long adayId = istek.candidateId() == null ? onceki.candidateId() : istek.candidateId();
        boolean katilimciDegisti = !mulakatciId.equals(onceki.interviewerId())
                || !adayId.equals(onceki.candidateId());
        boolean durumDegisti = istek.status() != null && istek.status() != durum;

        yetkiyiDenetle(mulakat, katilimciDegisti, durumDegisti, userId);
        if (istek.id() != null) {
            throw new InvalidRequestException("Birincil anahtar (id) PATCH ile değiştirilemez");
        }
        RoomAccess.requireSameRoom(onceki.roomId(), istek.roomId());
        if (durum == InterviewStatus.COMPLETED) {
            throw new InvalidRequestException("Tamamlanmış mülakat değiştirilemez");
        }

        Instant zaman = istek.scheduledAt() == null
                ? mulakat.getScheduledAt()
                : DatabaseInstants.toStorable(istek.scheduledAt(), "scheduledAt");
        boolean kategoriDegisti = istek.category() != null && istek.category() != mulakat.getCategory();
        if (durum != InterviewStatus.SCHEDULED) {
            if (katilimciDegisti) {
                throw new InvalidRequestException("Mülakatçı ve aday yalnız mülakat başlamadan değiştirilebilir");
            }
            // Koçun önerisi ve geri bildirim bu alanlara dayanır.
            if (kategoriDegisti || !zaman.equals(mulakat.getScheduledAt())
                    || farkli(istek.topic(), mulakat.getTopic())
                    || farkli(istek.questionRound1(), mulakat.getQuestionRound1())) {
                throw new InvalidRequestException(
                        "Konu, kategori, zaman ve soru yalnız mülakat başlamadan değiştirilebilir");
            }
        } else if (katilimciDegisti) {
            katilimcilariDegistir(mulakat, mulakatciId, adayId);
        }
        if (durumDegisti && !durum.canTransitionTo(istek.status())) {
            throw new InvalidRequestException("Mülakat durumu yalnız bir sonraki adıma geçebilir: "
                    + "SCHEDULED, ROUND_1, ROUND_2, COMPLETED");
        }

        if (istek.topic() != null) {
            mulakat.setTopic(istek.topic());
        }
        if (istek.category() != null) {
            mulakat.setCategory(istek.category());
        }
        if (istek.questionRound1() != null) {
            mulakat.setQuestionRound1(istek.questionRound1());
        } else if (kategoriDegisti) {
            mulakat.setQuestionRound1(soruSec(mulakat.getCategory(), mulakat.getTopic(), null));
        }
        mulakat.setScheduledAt(zaman);
        if (durumDegisti) {
            durumuIlerlet(mulakat, istek.status());
        }

        return kaydet(onceki, mulakat);
    }

    /**
     * Turu o turun mülakatçısı ilerletir; katılımcıları o anki mülakatçı değiştirir. Yoksa aday bu oturumda kendini
     * mülakatçı yapıp koçun verdiği beklenen cevabı okurdu. Koruma yalnız bu oturum içindir: aday, rolleri değişmiş
     * yeni bir oturum açıp benzer bir öneri alabilir (bilinen sınır). Tamamlanmış oturumda mülakatçı yoktur; her
     * değişiklik iş kuralıyla reddedilir.
     */
    private void yetkiyiDenetle(InterviewSession mulakat, boolean katilimciDegisti, boolean durumDegisti,
                                Long userId) {
        User turunMulakatcisi = mulakat.currentInterviewer();
        if (turunMulakatcisi == null || userId.equals(turunMulakatcisi.getId())) {
            return;
        }
        if (katilimciDegisti) {
            throw new ForbiddenOperationException("Mülakatçıyı ve adayı yalnız oturumun mülakatçısı değiştirebilir");
        }
        if (durumDegisti) {
            throw new ForbiddenOperationException("Turu yalnız o turun mülakatçısı ilerletebilir");
        }
    }

    // Yalnız değişen kişinin üyeliği aranır: biri odadan ayrılınca diğeri oturumu yine düzenleyebilir.
    private void katilimcilariDegistir(InterviewSession mulakat, Long mulakatciId, Long adayId) {
        ayniKisiOlamaz(mulakatciId, adayId);
        if (!mulakatciId.equals(mulakat.getInterviewer().getId())) {
            mulakat.setInterviewer(odaUyesiniBul(mulakat.getRoom(), mulakatciId));
        }
        if (!adayId.equals(mulakat.getCandidate().getId())) {
            mulakat.setCandidate(odaUyesiniBul(mulakat.getRoom(), adayId));
        }
    }

    // İkinci turun sorusu, tur başlarken aynı kategoriden ve ilk sorudan farklı seçilir (MUL-05).
    private void durumuIlerlet(InterviewSession mulakat, InterviewStatus yeniDurum) {
        mulakat.setStatus(yeniDurum);
        if (yeniDurum == InterviewStatus.ROUND_2) {
            mulakat.setQuestionRound2(
                    soruSec(mulakat.getCategory(), mulakat.getTopic(), mulakat.getQuestionRound1()));
        }
        mulakat.getRoom().touch(Instant.now(saat));
    }

    private static boolean farkli(String gonderilen, String saklanan) {
        return gonderilen != null && !gonderilen.equals(saklanan);
    }

    // Aynı değerleri yineleyen güncelleme bir değişiklik değildir; olay yayınlanmaz.
    private InterviewSessionResponse kaydet(InterviewSessionResponse onceki, InterviewSession mulakat) {
        InterviewSessionResponse sonraki = InterviewSessionResponse.from(mulakatDeposu.update(mulakat));
        if (!sonraki.equals(onceki)) {
            oturumDegisti(sonraki.roomId(), sonraki.id());
        }
        return sonraki;
    }

    private void oturumDegisti(Long roomId, Long oturumId) {
        olayYayinci.publishEvent(new RoomEvent(RoomEventType.SESSION_CHANGED, roomId, Instant.now(saat),
                new SessionChanged(oturumId, SessionChanged.Kind.INTERVIEW)));
    }

    private String soruSec(InterviewCategory kategori, String konu, String haricSoru) {
        if (kategori == InterviewCategory.BEHAVIORAL) {
            return davranissalSoruSaglayici.nextQuestion(konu, haricSoru);
        }
        return teknikSoruSaglayici.nextQuestion(konu, haricSoru);
    }

    private void ayniKisiOlamaz(Long mulakatciId, Long adayId) {
        if (mulakatciId.equals(adayId)) {
            throw new InvalidRequestException("Mülakatçı ve aday aynı kişi olamaz");
        }
    }

    /**
     * Değiştirilecek oturum; yalnız odanın üyesi olan iki katılımcısına açıktır. Odası yalnız oturumdan
     * öğrenildiği için {@link RoomAccess#lockRoom}'daki istisnaya uyar: çağıran metot READ_COMMITTED ile çalışır
     * ve bundan önce hiçbir şey okumaz.
     */
    private InterviewSession odayiKilitleyipBul(Long id, Long userId) {
        Long roomId = mulakatDeposu.findRoomId(id)
                .orElseThrow(() -> new ResourceNotFoundException("Mülakat oturumu", id));
        odaErisimi.lockRoom(roomId);
        odaErisimi.requireMember(roomId, userId);

        InterviewSession mulakat = mulakatiBul(id);
        if (!mulakat.isParticipant(userId)) {
            throw new ForbiddenOperationException("Bu işlemi yalnız oturumun mülakatçısı veya adayı yapabilir");
        }
        return mulakat;
    }

    private InterviewSession mulakatiBul(Long id) {
        Optional<InterviewSession> bulunan = mulakatDeposu.findById(id);
        if (bulunan.isEmpty()) {
            throw new ResourceNotFoundException("Mülakat oturumu", id);
        }
        return bulunan.get();
    }

    // Olmayan kullanıcı 404, odanın üyesi olmayan 400 alır. Yetkiden sonra çağrılır; yoksa yetkisiz biri
    // hangi id'lerin var olduğunu buradan öğrenirdi.
    private User odaUyesiniBul(Room oda, Long userId) {
        Optional<RoomMembership> uyelik = uyelikDeposu.findByRoomIdAndUserId(oda.getId(), userId);
        if (uyelik.isPresent()) {
            return uyelik.get().getUser();
        }
        if (kullaniciDeposu.findById(userId).isEmpty()) {
            throw new ResourceNotFoundException("Kullanıcı", userId);
        }
        throw new InvalidRequestException("Mülakatçı ve aday odanın üyesi olmalı");
    }
}
