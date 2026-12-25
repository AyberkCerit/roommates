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

import com.roommates.common.error.ConflictException;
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
import com.roommates.room.RoomRepository;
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
    private final StudyParticipantRepository katilimDeposu;
    private final StudyTimerRegistry zamanlayicilar;
    private final RoomRepository odaDeposu;
    private final RoomAccess odaErisimi;
    private final ApplicationEventPublisher olayYayinci;
    private final Clock saat;
    private final int varsayilanCalismaDakikasi;
    private final int varsayilanMolaDakikasi;

    public StudySessionServiceImpl(StudySessionRepository oturumDeposu,
                                   StudyParticipantRepository katilimDeposu,
                                   StudyTimerRegistry zamanlayicilar,
                                   RoomRepository odaDeposu,
                                   RoomAccess odaErisimi,
                                   ApplicationEventPublisher olayYayinci,
                                   Clock saat,
                                   @Value("${roommates.study.default-focus-minutes}") int varsayilanCalismaDakikasi,
                                   @Value("${roommates.study.default-break-minutes}") int varsayilanMolaDakikasi) {
        this.oturumDeposu = oturumDeposu;
        this.katilimDeposu = katilimDeposu;
        this.zamanlayicilar = zamanlayicilar;
        this.odaDeposu = odaDeposu;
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
                .map(StudySessionResponse::from)
                .toList();
        return PageResponse.of(oturumlar, sayfa, oturumDeposu.count(roomId, durum, userId));
    }

    @Override
    @Transactional(readOnly = true)
    public StudySessionResponse findById(Long id, Long userId) {
        StudySession oturum = oturumuBul(id);
        odaErisimi.requireMember(oturum.getRoom().getId(), userId);
        return StudySessionResponse.from(oturum);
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

        return StudySessionResponse.from(yeniOturum);
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public StudySessionResponse update(Long id, StudySessionUpdateRequest istek, Long userId) {
        StudySession oturum = odayiKilitleyipBul(id, userId);

        RoomAccess.requireSameRoom(oturum.getRoom().getId(), istek.roomId());
        StudySessionResponse onceki = StudySessionResponse.from(oturum);
        // Süreler durumdan önce: oturumu başlatan istek zamanlayıcıyı yeni değerlerle kurar.
        sureleriDegistir(oturum, istek.focusMinutes(), istek.breakMinutes(), istek.rounds());
        oturum.setTitle(istek.title());
        durumuDegistir(oturum, istek.status());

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
        StudySessionResponse onceki = StudySessionResponse.from(oturum);
        sureleriDegistir(oturum, istek.focusMinutes(), istek.breakMinutes(), istek.rounds());
        if (istek.title() != null) {
            oturum.setTitle(istek.title());
        }
        if (istek.status() != null) {
            durumuDegistir(oturum, istek.status());
        }

        return kaydet(onceki, oturum);
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void delete(Long id, Long userId) {
        StudySession oturum = odayiKilitleyipBul(id, userId);
        Long roomId = oturum.getRoom().getId();
        if (oturum.getStatus() == StudySessionStatus.FINISHED) {
            throw new InvalidRequestException("Biten oturum silinemez");
        }
        oturumDeposu.delete(oturum);
        olayYayinci.publishEvent(new TimerStopped(id));
        oturumDegisti(roomId, id);
    }

    // Aynı değerleri yineleyen güncelleme bir değişiklik değildir; olay yayınlanmaz.
    private StudySessionResponse kaydet(StudySessionResponse onceki, StudySession oturum) {
        StudySessionResponse sonraki = StudySessionResponse.from(oturumDeposu.update(oturum));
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
        if (yeniDurum == StudySessionStatus.RUNNING) {
            baslat(oturum, simdi);
        } else {
            Instant sinir = oturum.scheduledEnd();
            bitir(oturum, sinir.isBefore(simdi) ? sinir : simdi);
        }
        oturum.getRoom().touch(simdi);
    }

    private void baslat(StudySession oturum, Instant an) {
        Long roomId = oturum.getRoom().getId();
        if (oturumDeposu.existsByRoomIdAndStatus(roomId, StudySessionStatus.RUNNING)) {
            throw new ConflictException("Bu odada zaten çalışan bir oturum var");
        }
        oturum.setStatus(StudySessionStatus.RUNNING);
        oturum.setStartedAt(an);
        olayYayinci.publishEvent(new TimerStarted(oturum.getId(), roomId, an, oturum.getFocusMinutes(),
                oturum.getBreakMinutes(), oturum.getRounds()));
    }

    private void bitir(StudySession oturum, Instant istenen) {
        // Saat geri alınmışsa bitiş başlangıçtan önceye düşmesin.
        Instant an = istenen.isBefore(oturum.getStartedAt()) ? oturum.getStartedAt() : istenen;
        oturum.setStatus(StudySessionStatus.FINISHED);
        oturum.setFinishedAt(an);
        katilimDeposu.findOpenBySessionId(oturum.getId()).forEach(katilim -> katilim.leave(an));
        olayYayinci.publishEvent(new TimerStopped(oturum.getId()));
    }

    // Evre ve odak süresi bunlardan hesaplanır; başlamış oturumda değişemez. Aynı değer değişiklik sayılmaz.
    private void sureleriDegistir(StudySession oturum, Integer calisma, Integer mola, Integer tur) {
        boolean degisiyor = calisma != null && !calisma.equals(oturum.getFocusMinutes())
                || mola != null && !mola.equals(oturum.getBreakMinutes())
                || tur != null && !tur.equals(oturum.getRounds());
        if (!degisiyor) {
            return;
        }
        if (oturum.getStatus() != StudySessionStatus.PLANNED) {
            throw new InvalidRequestException("Süreler ve tur sayısı yalnız başlamamış oturumda değiştirilebilir");
        }
        if (calisma != null) {
            oturum.setFocusMinutes(calisma);
        }
        if (mola != null) {
            oturum.setBreakMinutes(mola);
        }
        if (tur != null) {
            oturum.setRounds(tur);
        }
    }

    @Override
    @Transactional
    public void finishIfDue(Long roomId, Long sessionId, Instant simdi) {
        // Kilit ilk erişimdir; oda silinmişse oturumu da silinmiştir.
        boolean odaVar = odaDeposu.findByIdForUpdate(roomId).isPresent();
        Optional<StudySession> bulunan = odaVar ? oturumDeposu.findById(sessionId) : Optional.empty();
        if (bulunan.isEmpty() || bulunan.get().getStatus() != StudySessionStatus.RUNNING) {
            zamanlayicilar.unregister(sessionId);
            return;
        }
        StudySession oturum = bulunan.get();
        Instant sinir = oturum.scheduledEnd();
        if (simdi.isBefore(sinir)) {
            return;
        }
        bitir(oturum, sinir);
        oturumDegisti(roomId, sessionId);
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
}
