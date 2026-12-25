package com.roommates.study;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

import com.roommates.common.event.RoomEvent;
import com.roommates.common.event.RoomEventType;

/**
 * Çalışan oturumların bellekteki defteri. Yalnız commit'ten sonra değişir; geri alınan işlem iz bırakmaz.
 * Kayıt bayat kalabilir, kararı veren her zaman veritabanı satırıdır.
 */
@Component
public class StudyTimerRegistry {
    private static final Logger logYazici = LoggerFactory.getLogger(StudyTimerRegistry.class);

    private final StudySessionRepository oturumDeposu;
    private final Clock saat;
    private final Map<Long, Timer> calisanZamanlayicilar = new ConcurrentHashMap<>();

    public StudyTimerRegistry(StudySessionRepository oturumDeposu, Clock saat) {
        this.oturumDeposu = oturumDeposu;
        this.saat = saat;
    }

    /**
     * Bir çalışan oturumun ticker'a gereken bilgisi.
     *
     * @param announced son duyurulan evre; henüz duyurulmadıysa {@code null}
     */
    record Timer(TimerStarted start, StudyPhase announced) {
        StudyPhase phaseAt(Instant now) {
            return StudyClock.phaseAt(start.startedAt(), start.focusMinutes(), start.breakMinutes(), start.rounds(),
                    now);
        }
    }

    @PostConstruct
    public void init() {
        Instant simdi = Instant.now(saat);
        List<StudySession> calisanOturumlar = oturumDeposu.findByStatus(StudySessionStatus.RUNNING);
        for (StudySession oturum : calisanOturumlar) {
            TimerStarted baslangic = new TimerStarted(oturum.getId(), oturum.getRoom().getId(),
                    oturum.getStartedAt(), oturum.getFocusMinutes(), oturum.getBreakMinutes(), oturum.getRounds());
            // Süren evre yeniden başlatmadan sonra duyurulmaz.
            Timer kayit = new Timer(baslangic, null);
            calisanZamanlayicilar.put(oturum.getId(), new Timer(baslangic, kayit.phaseAt(simdi)));
        }
        logYazici.info("StudyTimerRegistry: " + calisanZamanlayicilar.size() + " çalışan oturum yüklendi");
    }

    @PreDestroy
    public void shutdown() {
        int sayi = calisanZamanlayicilar.size();
        calisanZamanlayicilar.clear();
        logYazici.info("StudyTimerRegistry: " + sayi + " zamanlayıcı kapatıldı");
    }

    @TransactionalEventListener
    public void register(TimerStarted baslayan) {
        calisanZamanlayicilar.put(baslayan.sessionId(), new Timer(baslayan, null));
    }

    @TransactionalEventListener
    public void stopped(TimerStopped duran) {
        unregister(duran.sessionId());
    }

    /** Silinen odanın oturumları veritabanından gitti; kayıtları da kalmasın. */
    @TransactionalEventListener
    public void roomDeleted(RoomEvent olay) {
        if (olay.type() == RoomEventType.ROOM_DELETED) {
            calisanZamanlayicilar.values().removeIf(kayit -> kayit.start().roomId().equals(olay.roomId()));
        }
    }

    public void unregister(Long sessionId) {
        calisanZamanlayicilar.remove(sessionId);
    }

    public boolean isActive(Long sessionId) {
        return calisanZamanlayicilar.containsKey(sessionId);
    }

    List<Timer> timers() {
        return List.copyOf(calisanZamanlayicilar.values());
    }

    /** Arada kayıt değiştiyse veya çıkarıldıysa bir şey yapmaz. */
    void announced(Timer kayit, StudyPhase evre) {
        calisanZamanlayicilar.replace(kayit.start().sessionId(), kayit, new Timer(kayit.start(), evre));
    }
}
