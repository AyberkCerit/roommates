package com.roommates.common.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.roommates.support.AbstractIT;

/** Gövde bean doğrulamasından önce okunur: büyük gövde ve çok uzun metin okunurken reddedilmeli (§4.4). */
class RequestLimitIT extends AbstractIT {
    private static final int GOVDE_SINIRI = 1024 * 1024;

    @Test
    void overlongText_isRefusedWhileReading() {
        String uzun = "a".repeat(20_001);

        MvcTestResult cevap = giris("{\"username\": \"" + uzun + "\", \"password\": \"Parola.2026\"}");

        assertOrtakGovde(cevap, HttpStatus.BAD_REQUEST, "İstek gövdesi okunamadı");
    }

    @Test
    void textAtTheLimit_reachesValidation() {
        String sinirda = "a".repeat(20_000);

        MvcTestResult cevap = giris("{\"username\": \"" + sinirda + "\"}");

        assertOrtakGovde(cevap, HttpStatus.BAD_REQUEST, "İstek doğrulanamadı");
    }

    // Her metin sınırın altında; büyük olan gövdenin kendisidir.
    @Test
    void oversizedBody_isRefused() {
        String govde = "{\"username\": \"ayse\", \"ek\": [" + "\"abcdefgh\",".repeat(100_000) + "1]}";
        assertThat(govde.length()).isGreaterThan(GOVDE_SINIRI);

        assertOrtakGovde(giris(govde), HttpStatus.CONTENT_TOO_LARGE, "İstek gövdesi 1 MB sınırını aşıyor");
    }

    @Test
    void oversizedDeleteBody_isRefused() {
        String govde = "{\"password\": \"x\"" + " ".repeat(GOVDE_SINIRI) + "}";

        assertOrtakGovde(send(HttpMethod.DELETE, users.create(), "/api/me", govde), HttpStatus.CONTENT_TOO_LARGE,
                "İstek gövdesi 1 MB sınırını aşıyor");
    }

    @ParameterizedTest
    @ValueSource(ints = {GOVDE_SINIRI, 100_000})
    void bodyUpToTheLimit_isRead(int boy) {
        String govde = "{\"username\": \"ayse\"" + " ".repeat(boy - "{\"username\": \"ayse\"}".length()) + "}";
        assertThat(govde.getBytes(StandardCharsets.UTF_8)).hasSize(boy);

        assertOrtakGovde(giris(govde), HttpStatus.BAD_REQUEST, "İstek doğrulanamadı");
    }

    private MvcTestResult giris(String govde) {
        return mvc.post().uri("/api/auth/login").contentType(MediaType.APPLICATION_JSON).content(govde).exchange();
    }

    private static void assertOrtakGovde(MvcTestResult cevap, HttpStatus durum, String mesaj) {
        assertThat(cevap).hasStatus(durum);
        assertThat((Integer) read(cevap, "$.status")).isEqualTo(durum.value());
        assertThat((String) read(cevap, "$.message")).isEqualTo(mesaj);
        assertThat((String) read(cevap, "$.path")).startsWith("/api/");
    }
}
