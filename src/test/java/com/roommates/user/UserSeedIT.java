package com.roommates.user;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import java.util.function.Consumer;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.roommates.support.AbstractIT;
import com.roommates.support.CapturedLogs;

/** Açılıştaki örnek kullanıcı kurulumunu yeniden çalıştırır; değişiklikler geri alınır. */
class UserSeedIT extends AbstractIT {
    private UserService servis;
    private JdbcTemplate veritabani;
    private TransactionTemplate islem;

    @BeforeEach
    void hazirla(ApplicationContext baglam) {
        servis = baglam.getBean(UserService.class);
        veritabani = new JdbcTemplate(baglam.getBean(DataSource.class));
        islem = new TransactionTemplate(baglam.getBean(PlatformTransactionManager.class));
    }

    @Test
    void renamedSeedUser_isNotRecreated() {
        seedAfter("mehmet", vt -> vt.update("UPDATE users SET username = ? WHERE username = 'mehmet'",
                "yeni-" + UUID.randomUUID().toString().substring(0, 8)));
    }

    @Test
    void seedEmailTakenBySomeoneElse_skipsThatSeedUser() {
        String ad = "kayit-" + UUID.randomUUID().toString().substring(0, 8);
        // Silinen "pasif" hesabının adresiyle başka biri kaydolmuş gibi: ad boşta, e-posta dolu.
        seedAfter("pasif", vt -> vt.update("UPDATE users SET username = ? WHERE username = 'pasif'", ad));
    }

    @Test
    void adminNameWithoutAdminRole_isWarned() {
        islem.executeWithoutResult(durum -> {
            durum.setRollbackOnly();
            veritabani.update("DELETE ur FROM user_roles ur JOIN users u ON u.id = ur.user_id "
                    + "JOIN roles r ON r.id = ur.role_id WHERE u.username = 'admin' AND r.name = 'ROLE_ADMIN'");

            try (CapturedLogs kayitlar = new CapturedLogs("com.roommates.user")) {
                servis.seedDefaultUsers("Admin.2026!", "", "", "");

                assertThat(kayitlar.messages()).anyMatch(kayit -> kayit.contains("ROLE_ADMIN"));
            }
        });
    }

    private void seedAfter(String seedAdi, Consumer<JdbcTemplate> degisiklik) {
        String eposta = seedAdi + "@roommates.local";
        islem.executeWithoutResult(durum -> {
            durum.setRollbackOnly();
            degisiklik.accept(veritabani);

            try (CapturedLogs kayitlar = new CapturedLogs("com.roommates.user")) {
                servis.seedDefaultUsers("Admin.2026!", "Ayse.2026!", "Mehmet.2026!", "Pasif.2026!");

                assertThat(kayitlar.messages())
                        .anyMatch(kayit -> kayit.contains(seedAdi))
                        .noneMatch(kayit -> kayit.contains(eposta));
            }
            assertThat(veritabani.queryForObject("SELECT COUNT(*) FROM users WHERE username = ?",
                    Integer.class, seedAdi)).isZero();
        });
    }
}
