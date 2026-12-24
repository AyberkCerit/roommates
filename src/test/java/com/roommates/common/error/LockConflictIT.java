package com.roommates.common.error;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.HttpMethod.DELETE;
import static org.springframework.http.HttpMethod.PATCH;

import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationContext;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.roommates.room.RoomType;
import com.roommates.room.RoomVisibility;
import com.roommates.support.AbstractIT;
import com.roommates.support.CapturedLogs;
import com.roommates.support.TestUsers.TestUser;

/** Gerçek bir kilit çakışması: satır ayrı bir bağlantıda tutulur, istek 1 saniyede vazgeçer. */
@TestPropertySource(properties =
        "spring.datasource.hikari.connection-init-sql=SET SESSION innodb_lock_wait_timeout = 1")
class LockConflictIT extends AbstractIT {
    private DataSource veriKaynagi;

    @BeforeEach
    void hazirla(ApplicationContext baglam) {
        veriKaynagi = baglam.getBean(DataSource.class);
    }

    @Test
    void conflictWhileReading_isConflict() throws SQLException {
        TestUser sahip = users.create();
        Long oda = rooms.create(sahip, RoomType.WATCH, RoomVisibility.PUBLIC, 4);

        assertConflictWhileLocked("rooms", oda, PATCH, sahip, "/api/rooms/" + oda, "{\"name\": \"Yeni Ad\"}");
    }

    // Değişiklik commit sırasında yazılır; hata servis metodundan çıktıktan sonra doğar.
    @Test
    void conflictAtCommit_isConflict() throws SQLException {
        TestUser hedef = users.create();

        assertConflictWhileLocked("users", hedef.id(), PATCH, hedef, "/api/me", "{\"displayName\": \"Yeni\"}");
    }

    // Kullanıcı silme kendi flush hatalarını "silinemez" diye çevirir; kilit çakışması o değildir.
    @Test
    void conflictWhileDeletingUser_isConflict() throws SQLException {
        TestUser hedef = users.create();

        assertConflictWhileLocked("users", hedef.id(), DELETE, users.admin(), "/api/users/" + hedef.id(), null);
    }

    private void assertConflictWhileLocked(String tablo, Long id, HttpMethod metot, TestUser kisi, String yol,
                                           String govde) throws SQLException {
        try (Connection baglanti = veriKaynagi.getConnection(); Statement komut = baglanti.createStatement();
             CapturedLogs kayitlar = new CapturedLogs("com.roommates")) {
            baglanti.setAutoCommit(false);
            komut.executeQuery("SELECT id FROM " + tablo + " WHERE id = " + id + " FOR UPDATE").close();
            try {
                MvcTestResult cevap = send(metot, kisi, yol, govde);

                assertThat(cevap).hasStatus(HttpStatus.CONFLICT);
                assertThat(cevap).bodyJson().extractingPath("$.message")
                        .isEqualTo("Kayıt şu anda başka bir işlemle değişiyor, yeniden deneyin");
                assertThat(kayitlar.messages()).anyMatch(kayit -> kayit.contains("kod=1205"));
            } finally {
                baglanti.rollback();
                baglanti.setAutoCommit(true);
            }
        }
    }
}
