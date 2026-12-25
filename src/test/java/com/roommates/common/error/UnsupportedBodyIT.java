package com.roommates.common.error;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.test.web.servlet.client.EntityExchangeResult;
import org.springframework.test.web.servlet.client.RestTestClient;

import com.jayway.jsonpath.JsonPath;

import com.roommates.support.AbstractIT;
import com.roommates.support.TestUsers.TestUser;

/** API yalnız JSON alır; form ve multipart gövde, bozuk olsun olmasın, 415'tir (§4.4). Gerçek sunucu ister. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class UnsupportedBodyIT extends AbstractIT {
    // İçerik türü ve gövde: her tür için sağlam ve bozuk örnek.
    private static final List<String[]> GOVDELER = List.of(
            new String[] {"application/x-www-form-urlencoded", "name=a&password=b"},
            new String[] {"application/x-www-form-urlencoded", "a=%zz&=b"},
            new String[] {"multipart/form-data; boundary=x",
                    "--x\r\nContent-Disposition: form-data; name=\"a\"\r\n\r\nb\r\n--x--\r\n"},
            new String[] {"multipart/form-data; boundary=x", "--x\r\nbozuk"},
            new String[] {"multipart/form-data", "bozuk"});

    private RestTestClient istemci;

    @BeforeEach
    void hazirla(ApplicationContext baglam) {
        String adres = "http://localhost:" + baglam.getEnvironment().getRequiredProperty("local.server.port");
        istemci = RestTestClient.bindToServer(new JdkClientHttpRequestFactory()).baseUrl(adres).build();
    }

    @Test
    void everyEndpointWithABody_answers415() {
        TestUser yonetici = users.admin();
        List<String> uclar = govdeAlanUclar();
        assertThat(uclar).contains("PATCH /api/me", "POST /api/rooms", "POST /api/auth/login",
                "POST /api/auth/register");

        List<String> yanlislar = new ArrayList<>();
        for (String uc : uclar) {
            String[] parca = uc.split(" ");
            String yol = parca[1].replaceAll("\\{[^}]+}", "999999999");
            // Giriş ve kayıt token'sız da aynı cevabı vermeli.
            String yetki = yol.startsWith("/api/auth/") ? "" : yonetici.bearer();
            for (String[] govde : GOVDELER) {
                EntityExchangeResult<String> cevap = istemci.method(HttpMethod.valueOf(parca[0])).uri(yol)
                        .header(HttpHeaders.AUTHORIZATION, yetki)
                        .header(HttpHeaders.CONTENT_TYPE, govde[0])
                        .body(govde[1].getBytes())
                        .exchange().expectBody(String.class).returnResult();
                String metin = cevap.getResponseBody();
                if (cevap.getStatus().value() != 415 || metin == null
                        || !"İstek gövdesinin içerik türü desteklenmiyor".equals(JsonPath.read(metin, "$.message"))) {
                    yanlislar.add(uc + " [" + govde[0] + " " + govde[1].length() + "] -> " + cevap.getStatus().value());
                }
            }
        }

        assertThat(yanlislar).isEmpty();
    }

    private List<String> govdeAlanUclar() {
        String belge = istemci.get().uri("/v3/api-docs").exchange().expectBody(String.class)
                .returnResult().getResponseBody();
        Map<String, Map<String, Map<String, Object>>> yollar = JsonPath.read(belge, "$.paths");
        List<String> uclar = new ArrayList<>();
        yollar.forEach((yol, islemler) -> islemler.forEach((metot, islem) -> {
            if (islem.containsKey("requestBody")) {
                uclar.add(metot.toUpperCase() + " " + yol);
            }
        }));
        return uclar;
    }
}
