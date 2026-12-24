package com.roommates.common.error;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doAnswer;

import java.util.UUID;
import java.util.function.Consumer;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationContext;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.roommates.support.AbstractIT;
import com.roommates.support.CapturedLogs;
import com.roommates.user.User;
import com.roommates.user.UserRepository;

/** Yalnız gerçek kısıt ihlali çakışmadır; hataları veritabanı üretsin diye kayıt, yazılmadan önce bozulur. */
@MockitoSpyBean(types = UserRepository.class)
class DataIntegrityIT extends AbstractIT {
    private UserRepository kullaniciDeposu;

    @BeforeEach
    void hazirla(ApplicationContext baglam) {
        kullaniciDeposu = baglam.getBean(UserRepository.class);
    }

    @Test
    void uniqueViolation_isConflict() {
        try (CapturedLogs kayitlar = new CapturedLogs("com.roommates")) {
            MvcTestResult cevap = kaydolBozarak(kullanici -> kullanici.setUsername("admin"));

            assertThat(cevap).hasStatus(HttpStatus.CONFLICT);
            assertThat(cevap).bodyJson().extractingPath("$.message")
                    .isEqualTo("Kayıt mevcut verilerle çakışıyor");
            assertThat(kayitlar.messages()).anyMatch(kayit -> kayit.contains("kod=1062"));
        }
    }

    @Test
    void truncatedValue_isServerErrorAndLogsOnlySummary() {
        String uzun = "gizli".repeat(30);
        try (CapturedLogs kayitlar = new CapturedLogs("com.roommates")) {
            MvcTestResult cevap = kaydolBozarak(kullanici -> kullanici.setDisplayName(uzun));

            assertThat(cevap).hasStatus(HttpStatus.INTERNAL_SERVER_ERROR);
            assertThat(cevap).bodyJson().extractingPath("$.message").isEqualTo("Beklenmeyen bir hata oluştu");
            assertThat(cevap).bodyJson().extractingPath("$.path").isEqualTo("/api/auth/register");
            assertThat(kayitlar.messages())
                    .anyMatch(kayit -> kayit.contains("SQLState=22001"))
                    .noneMatch(kayit -> kayit.contains("gizli") || kayit.contains("Data too long"));
        }
    }

    private MvcTestResult kaydolBozarak(Consumer<User> bozma) {
        String ad = "veri-" + UUID.randomUUID().toString().substring(0, 8);
        doAnswer(cagri -> {
            bozma.accept(cagri.getArgument(0));
            return cagri.callRealMethod();
        }).when(kullaniciDeposu).save(argThat(kullanici -> kullanici != null && ad.equals(kullanici.getUsername())));

        return mvc.post().uri("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\": \"" + ad + "\", \"email\": \"" + ad + "@example.com\", "
                        + "\"displayName\": \"Veri\", \"password\": \"Test.2026!\"}")
                .exchange();
    }
}
