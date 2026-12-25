package com.roommates.support;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;

import javax.sql.DataSource;

/** Bir satırı ayrı bağlantıda tutarken istek bekletir; araya kesin olarak bir değişiklik sokmak için. */
public final class RowLock {
    private RowLock() {
    }

    /**
     * {@code tablo} satırını kilitler, isteği başka iş parçacığında başlatır ve istek bir kilitte beklemeye
     * başlayınca {@code arada} komutlarını aynı transaction'da çalıştırıp commit eder.
     */
    public static <T> CompletableFuture<T> whileRequestWaits(DataSource veriKaynagi, String tablo, Long id,
                                                             Supplier<T> istek, String... arada)
            throws SQLException, InterruptedException {
        try (Connection baglanti = veriKaynagi.getConnection(); Statement komut = baglanti.createStatement()) {
            baglanti.setAutoCommit(false);
            try {
                komut.executeQuery("SELECT id FROM " + tablo + " WHERE id = " + id + " FOR UPDATE").close();
                CompletableFuture<T> bekleyen = CompletableFuture.supplyAsync(istek);
                bekleyeniBekle(veriKaynagi);
                for (String sorgu : arada) {
                    komut.executeUpdate(sorgu);
                }
                baglanti.commit();
                return bekleyen;
            } finally {
                baglanti.rollback();
                baglanti.setAutoCommit(true);
            }
        }
    }

    private static void bekleyeniBekle(DataSource veriKaynagi) throws SQLException, InterruptedException {
        try (Connection baglanti = veriKaynagi.getConnection(); Statement komut = baglanti.createStatement()) {
            for (int deneme = 0; deneme < 200; deneme++) {
                // innodb_trx görüntüsü 100 ms'de bir yenilenir.
                Thread.sleep(120);
                try (ResultSet sonuc = komut.executeQuery(
                        "SELECT COUNT(*) FROM information_schema.innodb_trx WHERE trx_state = 'LOCK WAIT'")) {
                    sonuc.next();
                    if (sonuc.getInt(1) > 0) {
                        return;
                    }
                }
            }
        }
        throw new IllegalStateException("İstek kilit beklemeye başlamadı");
    }
}
