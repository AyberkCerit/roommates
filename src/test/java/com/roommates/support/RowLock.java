package com.roommates.support;

import java.sql.Connection;
import java.sql.PreparedStatement;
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
     * <p>
     * Bekleyen sorgu süreç listesinde aranır: ek yetkisi olmayan kullanıcı orada kendi bağlantılarını görür,
     * yalnız bu testin şemasındakiler sayılır.
     */
    public static <T> CompletableFuture<T> whileRequestWaits(DataSource veriKaynagi, String tablo, Long id,
                                                             Supplier<T> istek, String... arada)
            throws SQLException, InterruptedException {
        try (Connection baglanti = veriKaynagi.getConnection(); Statement komut = baglanti.createStatement()) {
            baglanti.setAutoCommit(false);
            try {
                komut.executeQuery("SELECT id FROM " + tablo + " WHERE id = " + id + " FOR UPDATE").close();
                CompletableFuture<T> bekleyen = CompletableFuture.supplyAsync(istek);
                bekleyeniBekle(veriKaynagi, tablo, bekleyen);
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

    private static void bekleyeniBekle(DataSource veriKaynagi, String tablo, CompletableFuture<?> istek)
            throws SQLException, InterruptedException {
        try (Connection baglanti = veriKaynagi.getConnection(); PreparedStatement sorgu = baglanti.prepareStatement(
                // TIME tam saniyedir; bir saniyedir bitmeyen sorgu kilitte bekliyor demektir.
                "SELECT COUNT(*) FROM information_schema.processlist WHERE db = DATABASE() "
                        + "AND id <> CONNECTION_ID() AND command <> 'Sleep' AND time >= 1 AND info LIKE ?")) {
            sorgu.setString(1, "%" + tablo + "%");
            for (int deneme = 0; deneme < 200 && !istek.isDone(); deneme++) {
                try (ResultSet sonuc = sorgu.executeQuery()) {
                    sonuc.next();
                    if (sonuc.getInt(1) > 0) {
                        return;
                    }
                }
                Thread.sleep(100);
            }
        }
        throw new IllegalStateException("İstek kilit beklemeye başlamadı");
    }
}
