package com.roommates.common.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.invocation.InvocationOnMock;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.roommates.support.AbstractIT;
import com.roommates.support.TestUsers;
import com.roommates.support.TestUsers.TestUser;

/**
 * Parola hesabı sıra bekleyebilir. Bekleyen istek veritabanı bağlantısı ya da satır kilidi tutarsa diğer istekler
 * de durur; bu yüzden hiçbir istek transaction içinde hesaplamaz.
 */
class PasswordHashingIT extends AbstractIT {
    private static final String PAROLA = "Yeni.Parola.2026";

    @MockitoSpyBean
    private PasswordEncoder kodlayici;

    private final List<Boolean> transactionAcikMiydi = new ArrayList<>();

    @BeforeEach
    void izle() {
        doAnswer(this::kaydet).when(kodlayici).encode(any());
        doAnswer(this::kaydet).when(kodlayici).matches(any(), any());
    }

    @Test
    void noRequestHashesInsideATransaction() {
        String ad = "ozet-" + System.nanoTime();
        TestUser yonetici = users.admin();
        TestUser kisi = users.create();
        transactionAcikMiydi.clear();

        assertThat(mvc.post().uri("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content(govde(ad, false))).hasStatus(HttpStatus.CREATED);
        assertThat(mvc.post().uri("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\": \"" + ad + "\", \"password\": \"" + PAROLA + "\"}")).hasStatus(HttpStatus.OK);
        assertThat(send(HttpMethod.POST, yonetici, "/api/users", govde(ad + "-y", true)))
                .hasStatus(HttpStatus.CREATED);
        assertThat(send(HttpMethod.PUT, yonetici, "/api/users/" + kisi.id(), govde(kisi.username(), true)))
                .hasStatus(HttpStatus.OK);
        assertThat(send(HttpMethod.PATCH, yonetici, "/api/users/" + kisi.id(),
                "{\"password\": \"" + PAROLA + "\"}")).hasStatus(HttpStatus.OK);
        assertThat(send(HttpMethod.PUT, kisi, "/api/me/password",
                "{\"currentPassword\": \"" + PAROLA + "\", \"newPassword\": \"" + PAROLA + "x\"}"))
                .hasStatus(HttpStatus.NO_CONTENT);
        assertThat(send(HttpMethod.DELETE, kisi, "/api/me", "{\"password\": \"" + PAROLA + "x\"}"))
                .hasStatus(HttpStatus.NO_CONTENT);

        assertThat(transactionAcikMiydi).hasSizeGreaterThanOrEqualTo(8).containsOnly(false);
    }

    private Object kaydet(InvocationOnMock cagri) throws Throwable {
        transactionAcikMiydi.add(TransactionSynchronizationManager.isActualTransactionActive());
        return cagri.callRealMethod();
    }

    // yonetici: ADMIN isteğinin rol ve etkinlik alanları eklenir.
    private static String govde(String ad, boolean yonetici) {
        String ek = !yonetici ? "" : ", \"roles\": [\"ROLE_USER\"], \"enabled\": true";
        return "{\"username\": \"" + ad + "\", \"password\": \"" + PAROLA + "\", \"email\": \"" + ad
                + "@ornek.com\", \"displayName\": \"Özet\"" + ek + "}";
    }
}
