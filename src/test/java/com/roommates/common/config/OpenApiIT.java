package com.roommates.common.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.roommates.support.AbstractIT;

class OpenApiIT extends AbstractIT {
    @Test
    void operationsWithAnIdInThePath_declare400() {
        List<String> eksikler = new ArrayList<>();
        yollar().forEach((yol, islemler) -> {
            if (yol.contains("{")) {
                islemler.forEach((metot, islem) -> {
                    if (!islem.responses().containsKey("400")) {
                        eksikler.add(metot + " " + yol);
                    }
                });
            }
        });

        assertThat(eksikler).isEmpty();
    }

    @Test
    void roomListAndCreate_doNotDeclare403() {
        Map<String, Islem> odalar = yollar().get("/api/rooms");

        assertThat(odalar.get("get").responses()).doesNotContainKey("403");
        assertThat(odalar.get("post").responses()).doesNotContainKey("403");
    }

    // Yazan her uç kilit çakışmasında 409 verebilir (§4.4). Giriş ucu kayıt yazmaz.
    @Test
    void writingOperations_declare409() {
        List<String> eksikler = new ArrayList<>();
        yollar().forEach((yol, islemler) -> islemler.forEach((metot, islem) -> {
            if (yol.startsWith("/api/") && !yol.equals("/api/auth/login")
                    && List.of("post", "put", "patch", "delete").contains(metot)
                    && !islem.responses().containsKey("409")) {
                eksikler.add(metot + " " + yol);
            }
        }));

        assertThat(eksikler).isEmpty();
    }

    private Map<String, Map<String, Islem>> yollar() {
        MvcTestResult belge = mvc.get().uri("/v3/api-docs").exchange();
        assertThat(belge).hasStatusOk();
        Map<String, Map<String, Map<String, Object>>> ham = read(belge, "$.paths");

        Map<String, Map<String, Islem>> yollar = new java.util.TreeMap<>();
        ham.forEach((yol, islemler) -> {
            Map<String, Islem> cevrilen = new java.util.TreeMap<>();
            islemler.forEach((metot, islem) -> cevrilen.put(metot, new Islem(yanitlar(islem))));
            yollar.put(yol, cevrilen);
        });
        return yollar;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> yanitlar(Map<String, Object> islem) {
        return (Map<String, Object>) islem.get("responses");
    }

    private record Islem(Map<String, Object> responses) {
    }
}
