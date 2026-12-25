package com.roommates.room;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.roommates.common.error.DatabaseErrorSummary;

/**
 * Etkinliksiz odaları siler (ODA-09). Her oda kendi transaction'ındadır; birindeki hata diğerlerini durdurmaz.
 * {@code roommates.rooms.cleanup-cron} değeri {@code -} ise kendiliğinden çalışmaz.
 */
@Component
public class InactiveRoomCleaner {
    private static final Logger logYazici = LoggerFactory.getLogger(InactiveRoomCleaner.class);

    private final RoomRepository odaDeposu;
    private final RoomDeletionService odaSilici;
    private final Clock saat;
    private final int etkinliksizGun;

    public InactiveRoomCleaner(RoomRepository odaDeposu,
                               RoomDeletionService odaSilici,
                               Clock saat,
                               @Value("${roommates.rooms.inactive-days}") int etkinliksizGun) {
        // 0 veya eksi değer bütün odaları sildirirdi.
        if (etkinliksizGun < 1) {
            throw new IllegalStateException("roommates.rooms.inactive-days en az 1 olmalı");
        }
        this.odaDeposu = odaDeposu;
        this.odaSilici = odaSilici;
        this.saat = saat;
        this.etkinliksizGun = etkinliksizGun;
    }

    /** @return silinen oda sayısı */
    @Scheduled(cron = "${roommates.rooms.cleanup-cron}", zone = "UTC")
    public int clean() {
        Instant sinir = Instant.now(saat).minus(etkinliksizGun, ChronoUnit.DAYS);
        int silinen = 0;
        for (Long roomId : odaDeposu.findIdsInactiveSince(sinir)) {
            try {
                if (odaSilici.deleteIfInactive(roomId, sinir)) {
                    silinen++;
                }
            } catch (RuntimeException hata) {
                logYazici.warn("Etkinliksiz oda silinemedi: id=" + roomId + " " + DatabaseErrorSummary.of(hata));
            }
        }
        logYazici.info("Etkinliksiz oda temizliği: " + silinen + " oda silindi");
        return silinen;
    }
}
