package com.roommates.study;

import java.time.Clock;
import java.time.Instant;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.roommates.common.error.DatabaseErrorSummary;
import com.roommates.common.event.RoomEvent;
import com.roommates.common.event.RoomEventType;

/**
 * Saniyede bir defterdeki oturumlara bakar: süresi dolanı bitirir, evresi değişeni duyurur. Defter boşsa
 * veritabanına dokunmaz. {@code roommates.study.tick-cron} değeri {@code -} ise kendiliğinden çalışmaz.
 */
@Component
@EnableScheduling
public class StudyTicker {
    private static final Logger logYazici = LoggerFactory.getLogger(StudyTicker.class);

    private final StudyTimerRegistry defter;
    private final StudySessionService oturumServisi;
    private final StudySessionRepository oturumDeposu;
    private final ApplicationEventPublisher olayYayinci;
    private final Clock saat;
    // Her saniye yinelenen hata günlüğü doldurmasın.
    private final Set<Long> hataVerenler = ConcurrentHashMap.newKeySet();

    public StudyTicker(StudyTimerRegistry defter,
                       StudySessionService oturumServisi,
                       StudySessionRepository oturumDeposu,
                       ApplicationEventPublisher olayYayinci,
                       Clock saat) {
        this.defter = defter;
        this.oturumServisi = oturumServisi;
        this.oturumDeposu = oturumDeposu;
        this.olayYayinci = olayYayinci;
        this.saat = saat;
    }

    @Scheduled(cron = "${roommates.study.tick-cron:* * * * * *}")
    public void tick() {
        tick(Instant.now(saat));
    }

    void tick(Instant simdi) {
        for (StudyTimerRegistry.Timer kayit : defter.timers()) {
            Long oturumId = kayit.start().sessionId();
            try {
                isle(kayit, simdi);
                hataVerenler.remove(oturumId);
            } catch (RuntimeException hata) {
                if (hataVerenler.add(oturumId)) {
                    logYazici.warn("Çalışma oturumu işlenemedi, yeniden denenecek: id=" + oturumId + " "
                            + DatabaseErrorSummary.of(hata));
                }
            }
        }
    }

    private void isle(StudyTimerRegistry.Timer kayit, Instant simdi) {
        TimerStarted baslayan = kayit.start();
        StudyPhase evre = kayit.phaseAt(simdi);
        if (evre.kind() == StudyPhase.Kind.DONE) {
            oturumServisi.finishIfDue(baslayan.roomId(), baslayan.sessionId(), simdi);
            return;
        }
        StudyPhase onceki = kayit.announced();
        if (onceki != null && onceki.kind() == evre.kind() && onceki.round() == evre.round()) {
            return;
        }
        // Bayat bir kayıt evre duyurmasın.
        if (oturumDeposu.findStatus(baslayan.sessionId()).orElse(null) != StudySessionStatus.RUNNING) {
            defter.unregister(baslayan.sessionId());
            return;
        }
        olayYayinci.publishEvent(new RoomEvent(RoomEventType.PHASE_CHANGED, baslayan.roomId(), simdi,
                new PhaseChanged(baslayan.sessionId(), evre)));
        defter.announced(kayit, evre);
    }
}
