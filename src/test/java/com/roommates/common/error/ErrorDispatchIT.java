package com.roommates.common.error;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doThrow;

import java.io.IOException;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.client.RestTestClient;

import com.roommates.support.AbstractIT;
import com.roommates.support.CapturedLogs;
import com.roommates.support.TestUsers.TestUser;
import com.roommates.user.UserRepository;

/**
 * Gerçek sunucu gerektiren hata cevapları: MockMvc /error yönlendirmesi yapmaz ve sorgu dizesini Tomcat gibi
 * çözmez.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@MockitoSpyBean(types = UserRepository.class)
class ErrorDispatchIT extends AbstractIT {
    private UserRepository kullaniciDeposu;
    private String adres;
    private RestTestClient istemci;

    @BeforeEach
    void hazirla(ApplicationContext baglam) {
        kullaniciDeposu = baglam.getBean(UserRepository.class);
        adres = "http://localhost:" + baglam.getEnvironment().getRequiredProperty("local.server.port");
        // Sınıf yolundaki Netty (Ollama başlatıcısından) yerine, önceden olduğu gibi JDK istemcisi.
        istemci = RestTestClient.bindToServer(new JdkClientHttpRequestFactory()).build();
    }

    @Test
    void databaseFailureDuringTokenCheck_returnsCommonBody() {
        TestUser kullanici = users.create();
        doThrow(new DataAccessResourceFailureException("db-sunucusu:3306 kapalı"))
                .when(kullaniciDeposu).findByIdWithRoles(kullanici.id());

        // Tomcat yakalanmamış hatayı yığın iziyle günlüğe yazar.
        try (CapturedLogs tomcat = new CapturedLogs("org.apache.catalina")) {
            assertHata(HttpMethod.GET, "/api/rooms", kullanici.bearer(),
                    HttpStatus.INTERNAL_SERVER_ERROR, "Beklenmeyen bir hata oluştu");
            assertThat(tomcat.messages()).anyMatch(kayit -> kayit.contains("threw exception"));
        }
    }

    @Test
    void requestRejectedByFirewall_returnsCommonBody() {
        assertHata(HttpMethod.GET, "/api/rooms;a=1", null, HttpStatus.BAD_REQUEST, "İstek işlenemedi");
    }

    @Test
    void errorPathCalledDirectly_isNotFound() {
        assertHata(HttpMethod.GET, "/error", null, HttpStatus.NOT_FOUND, "Yol bulunamadı");
        assertHata(HttpMethod.POST, "/error", null, HttpStatus.NOT_FOUND, "Yol bulunamadı");
    }

    @ParameterizedTest
    @ValueSource(strings = {"name=%zz", "q=%", "page=%2", "q=%ff"})
    void malformedQueryString_returnsCommonBody(String sorgu) throws IOException {
        // java.net.URI bozuk kaçışı kabul etmez; istek satırı elle yazılır.
        String cevap = hamIstek("GET /api/rooms?" + sorgu, users.create().bearer());

        assertThat(cevap).startsWith("HTTP/1.1 400")
                .contains("\"status\":400", "\"message\":\"İstek parametreleri okunamadı\"",
                        "\"path\":\"/api/rooms\"");
    }

    @Test
    void unsupportedMethod_returnsTurkishMessageAndKeepsAllowHeader() {
        String bearer = users.create().bearer();

        // Spring her 405'te uyarı yazar; beklenen uyarı test çıktısına düşmesin.
        try (CapturedLogs uyarilar = new CapturedLogs("org.springframework.web.servlet.PageNotFound")) {
            assertHata(HttpMethod.DELETE, "/api/rooms", bearer, HttpStatus.METHOD_NOT_ALLOWED,
                    "Bu yol için HTTP metodu desteklenmiyor")
                    .expectHeader().value(HttpHeaders.ALLOW,
                            izinliler -> assertThat(izinliler).contains("GET", "POST"));
        }
    }

    @Test
    void unacceptableResponseType_returnsCommonBody() {
        // assertHata "Accept: text/html" gönderir; liste yalnız JSON üretir.
        assertHata(HttpMethod.GET, "/api/rooms", users.create().bearer(), HttpStatus.NOT_ACCEPTABLE,
                "İstenen yanıt türü desteklenmiyor");
    }

    @Test
    void unsupportedContentType_returnsTurkishMessageAndKeepsAcceptHeader() {
        istemci.post().uri(adres + "/api/rooms")
                .header(HttpHeaders.AUTHORIZATION, users.create().bearer())
                .contentType(MediaType.TEXT_PLAIN)
                .body("oda")
                .exchange()
                .expectStatus().isEqualTo(HttpStatus.UNSUPPORTED_MEDIA_TYPE)
                .expectHeader().value(HttpHeaders.ACCEPT,
                        kabul -> assertThat(kabul).contains(MediaType.APPLICATION_JSON_VALUE))
                .expectBody()
                .jsonPath("$.length()").isEqualTo(5)
                .jsonPath("$.message").isEqualTo("İstek gövdesinin içerik türü desteklenmiyor")
                .jsonPath("$.path").isEqualTo("/api/rooms");
    }

    private String hamIstek(String istekSatiri, String yetki) throws IOException {
        URI sunucu = URI.create(adres);
        try (Socket baglanti = new Socket(sunucu.getHost(), sunucu.getPort())) {
            baglanti.setSoTimeout(10_000);
            String istek = istekSatiri + " HTTP/1.1\r\nHost: localhost\r\nAuthorization: " + yetki
                    + "\r\nConnection: close\r\n\r\n";
            baglanti.getOutputStream().write(istek.getBytes(StandardCharsets.US_ASCII));
            return new String(baglanti.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private RestTestClient.ResponseSpec assertHata(HttpMethod metot, String yol, String yetki,
                                                  HttpStatus durum, String mesaj) {
        // Tarayıcı gibi HTML isteyen istemci de JSON gövde alır.
        RestTestClient.RequestBodySpec istek = istemci.method(metot).uri(URI.create(adres + yol))
                .accept(MediaType.TEXT_HTML);
        if (yetki != null) {
            istek.header(HttpHeaders.AUTHORIZATION, yetki);
        }

        RestTestClient.ResponseSpec cevap = istek.exchange();
        cevap.expectStatus().isEqualTo(durum)
                .expectHeader().contentTypeCompatibleWith(MediaType.APPLICATION_JSON)
                .expectBody()
                .jsonPath("$.length()").isEqualTo(5)
                .jsonPath("$.timestamp").exists()
                .jsonPath("$.status").isEqualTo(durum.value())
                .jsonPath("$.error").isEqualTo(durum.getReasonPhrase())
                .jsonPath("$.message").isEqualTo(mesaj)
                .jsonPath("$.path").isEqualTo(yol);
        return cevap;
    }
}
