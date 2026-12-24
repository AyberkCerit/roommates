package com.roommates.common.error;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;

import com.roommates.support.AbstractIT;

/** Alan mesajları istemcinin ve sunucunun diline bakılmaksızın Türkçedir (SRS §4.4). */
class TurkishMessagesIT extends AbstractIT {
    private static final String GOVDE = "{\"username\": \"\", \"password\": \"parola\"}";

    @ParameterizedTest
    @ValueSource(strings = {"en", "en-US", "de"})
    void fieldErrors_ignoreAcceptLanguage(String dil) {
        assertTurkce(mvc.post().uri("/api/auth/login").header(HttpHeaders.ACCEPT_LANGUAGE, dil));
    }

    @Test
    void fieldErrors_withoutAcceptLanguage() {
        assertTurkce(mvc.post().uri("/api/auth/login"));
    }

    private void assertTurkce(org.springframework.test.web.servlet.assertj.MockMvcTester.MockMvcRequestBuilder istek) {
        var cevap = istek.contentType(MediaType.APPLICATION_JSON).content(GOVDE).exchange();

        assertThat(cevap).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(cevap).bodyJson().extractingPath("$.fieldErrors[0].message").isEqualTo("boş değer olamaz");
    }
}
