package com.roommates.support;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.UUID;

import org.testcontainers.mysql.MySQLContainer;

/**
 * Testlerin MySQL'i: TEST_DB_URL varsa o sunucu, yoksa paylaşılan tek konteyner.
 */
public final class TestDatabase {
    private static Server sunucu;

    private TestDatabase() {
    }

    /** Rastgele adlı boş bir şema açar; şema JVM kapanırken silinir. */
    public static Schema createSchema() {
        Server hedef = sunucu();
        String ad = "rm_test_" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
        calistir(hedef, "CREATE DATABASE " + ad);
        Runtime.getRuntime().addShutdownHook(new Thread(() -> calistir(hedef, "DROP DATABASE " + ad)));
        return new Schema(hedef.url() + "/" + ad, hedef.username(), hedef.password());
    }

    private static synchronized Server sunucu() {
        if (sunucu == null) {
            String url = System.getenv("TEST_DB_URL");
            if (url == null || url.isBlank()) {
                sunucu = konteynerBaslat();
            } else {
                sunucu = new Server(url, System.getenv("TEST_DB_USERNAME"), System.getenv("TEST_DB_PASSWORD"));
            }
        }
        return sunucu;
    }

    // Konteyneri Testcontainers'ın Ryuk süreci siler; burada durdurulmaz.
    private static Server konteynerBaslat() {
        MySQLContainer konteyner = new MySQLContainer("mysql:8.4");
        konteyner.start();
        String url = "jdbc:mysql://" + konteyner.getHost() + ":" + konteyner.getMappedPort(MySQLContainer.MYSQL_PORT);
        // Varsayılan test kullanıcısı yeni şema açamaz; root parolası onunkiyle aynıdır.
        return new Server(url, "root", konteyner.getPassword());
    }

    private static void calistir(Server hedef, String sql) {
        try (Connection baglanti = DriverManager.getConnection(hedef.url(), hedef.username(), hedef.password());
             Statement komut = baglanti.createStatement()) {
            komut.execute(sql);
        } catch (SQLException hata) {
            throw new IllegalStateException("Test veritabanında komut çalışmadı: " + sql, hata);
        }
    }

    public record Schema(String url, String username, String password) {
    }

    private record Server(String url, String username, String password) {
    }
}
