package com.roommates.common.error;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.Instant;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ApplicationContext;

import com.jayway.jsonpath.JsonPath;

import com.roommates.support.AbstractIT;

/** Controller'a ve filtrelere ulaşmadan Tomcat'in kendisinin reddettiği istekler. */
// Testlerde kök seviye warn'dır; Tomcat'in satırları canlıdaki varsayılan seviyede (info) görülsün.
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "logging.level.org.apache=info")
@ExtendWith(OutputCaptureExtension.class)
class ContainerErrorIT extends AbstractIT {
    private int kapi;

    @BeforeEach
    void hazirla(ApplicationContext baglam) {
        kapi = baglam.getEnvironment().getRequiredProperty("local.server.port", Integer.class);
    }

    // Reddedilen satır veya başlık token, parola ya da aranan ad taşıyabilir (PLT-07).
    @Test
    void rejectedRequests_leaveNoTraceInTheLog(CapturedOutput cikti) throws IOException {
        ham("GET /api/rooms HTTP/1.1", "Host: localhost", "X-Bad Header: IZ-BASLIK");
        ham("GET /api/rooms?name=IZ-SATIR|{} HTTP/1.1", "Host: localhost");
        ham("GET /actuator/info HTTP/1.1", "Host: localhost", "Cookie: IZ-CEREZ{}@=x y\"z");
        ham("GET /api/rooms HTTP/1.1", "Host: IZ-SUNUCU x/y");

        assertThat(cikti.getAll()).doesNotContain("IZ-BASLIK", "IZ-SATIR", "IZ-CEREZ", "IZ-SUNUCU");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "GET /api/rooms?q=IZ-GOVDE|{} HTTP/1.1",
            "GET /api/rooms/IZ-GOVDE%2F2 HTTP/1.1",
            "GET /api/rooms?q=<IZ-GOVDE> HTTP/1.1"})
    void containerError_hasTheCommonJsonBody(String istekSatiri) throws IOException {
        String cevap = ham(istekSatiri, "Host: localhost");

        String baslik = cevap.substring(0, cevap.indexOf("\r\n\r\n"));
        String govde = cevap.substring(cevap.indexOf('{'), cevap.lastIndexOf('}') + 1);
        assertThat(baslik).startsWith("HTTP/1.1 400").containsIgnoringCase("Content-Type: application/json");
        Instant zaman = Instant.parse(JsonPath.read(govde, "$.timestamp"));
        assertThat(zaman).isNotNull();
        assertThat((Integer) JsonPath.read(govde, "$.status")).isEqualTo(400);
        assertThat((String) JsonPath.read(govde, "$.error")).isEqualTo("Bad Request");
        assertThat((String) JsonPath.read(govde, "$.message")).isEqualTo("İstek işlenemedi");
        assertThat(cevap).doesNotContain("IZ-GOVDE", "Exception", "<html");
    }

    private String ham(String... satirlar) throws IOException {
        try (Socket soket = new Socket("localhost", kapi)) {
            soket.setSoTimeout(10_000);
            String istek = String.join("\r\n", satirlar) + "\r\nConnection: close\r\n\r\n";
            soket.getOutputStream().write(istek.getBytes(StandardCharsets.UTF_8));
            return new String(soket.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
