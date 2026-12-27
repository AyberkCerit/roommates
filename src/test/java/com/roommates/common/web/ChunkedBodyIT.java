package com.roommates.common.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

import com.roommates.support.AbstractIT;

/** Uzunluğu bildirilmeyen (chunked) gövde de sınıra takılır. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class ChunkedBodyIT extends AbstractIT {
    @LocalServerPort
    private int port;

    @Test
    void oversizedChunkedBody_isRefused() throws IOException, InterruptedException {
        byte[] govde = ("{\"username\": \"ayse\"" + " ".repeat(2 * 1024 * 1024) + "}")
                .getBytes(StandardCharsets.UTF_8);
        HttpRequest istek = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/api/auth/login"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofInputStream(() -> new ByteArrayInputStream(govde)))
                .build();

        try (HttpClient istemci = HttpClient.newHttpClient()) {
            HttpResponse<String> cevap = istemci.send(istek, HttpResponse.BodyHandlers.ofString());

            assertThat(cevap.statusCode()).isEqualTo(413);
            assertThat(cevap.body()).contains("\"message\":\"İstek gövdesi 1 MB sınırını aşıyor\"");
        }
    }
}
