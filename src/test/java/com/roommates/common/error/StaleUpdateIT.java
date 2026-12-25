package com.roommates.common.error;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.HttpMethod.PUT;

import java.util.concurrent.TimeUnit;

import javax.sql.DataSource;

import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationContext;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.roommates.support.AbstractIT;
import com.roommates.support.CapturedLogs;
import com.roommates.support.RowLock;
import com.roommates.support.TestUsers;
import com.roommates.support.TestUsers.TestUser;

/** Okunduktan sonra silinen satırı yazmak çakışmadır, sunucu hatası değildir. */
class StaleUpdateIT extends AbstractIT {
    @Test
    void updatingARowDeletedInTheMeantime_isConflict(ApplicationContext baglam) throws Exception {
        TestUser kisi = users.create();

        try (CapturedLogs kayitlar = new CapturedLogs("com.roommates")) {
            MvcTestResult cevap = RowLock.whileRequestWaits(baglam.getBean(DataSource.class), "users", kisi.id(),
                    () -> send(PUT, kisi, "/api/me/password", "{\"currentPassword\": \"" + TestUsers.PASSWORD
                            + "\", \"newPassword\": \"Yeni.2026!\"}"),
                    "DELETE FROM user_roles WHERE user_id = " + kisi.id(),
                    "DELETE FROM users WHERE id = " + kisi.id())
                    .get(30, TimeUnit.SECONDS);

            assertThat(cevap).hasStatus(HttpStatus.CONFLICT);
            assertThat(cevap).bodyJson().extractingPath("$.message")
                    .isEqualTo("Kayıt şu anda başka bir işlemle değişiyor, yeniden deneyin");
            assertThat(kayitlar.events()).filteredOn(olay -> olay.getFormattedMessage().contains("/api/me/password"))
                    .singleElement()
                    .satisfies(olay -> {
                        assertThat(olay.getLevel().toString()).isEqualTo("WARN");
                        assertThat(olay.getThrowableProxy()).isNull();
                        // Hangi varlık olduğu yazılır, hangi kayıt olduğu yazılmaz.
                        assertThat(olay.getFormattedMessage()).contains("varlık=User")
                                .doesNotContain("#" + kisi.id(), "id=" + kisi.id(), kisi.username());
                    });
        }
    }
}
