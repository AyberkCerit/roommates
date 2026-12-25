package com.roommates.study;

import java.time.Clock;
import java.time.Instant;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.stereotype.Component;

import com.roommates.common.error.DatabaseErrorSummary;
import com.roommates.common.event.RoomEvent;
import com.roommates.common.event.RoomEventType;

/**
 * Her çalışmada defterdeki oturumlara bakar: süresi dolanı bitirir, evresi değişeni duyurur. Defter boşsa
 * veritabanına dokunmaz. Ne sıklıkla çalışacağını {@link StudyTickSchedule} belirler.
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

    /** {@link StudyTickSchedule} çağırır. */
    public void tick() {
        // Saat her oturum için ayrı okunur: kilitte bekleyen bir oturum sonrakilerin evresini bayatlatmasın.
        tick(() -> Instant.now(saat));
    }

    void tick(Instant simdi) {
        tick(() -> simdi);
    }

    private void tick(Supplier<Instant> an) {
        for (StudyTimerRegistry.Timer kayit : defter.timers()) {
            Long oturumId = kayit.start().sessionId();
            try {
                isle(kayit, an.get());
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
