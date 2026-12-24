package com.roommates.study;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.HttpMethod.POST;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import tools.jackson.databind.json.JsonMapper;

import com.roommates.room.RoomType;
import com.roommates.room.RoomVisibility;
import com.roommates.support.AbstractIT;
import com.roommates.support.TestUsers.TestUser;

/** Çalışma oturumu isteğinin alan sınırları: POST, PUT ve PATCH aynı kuralı uygular. */
class StudyLimitsIT extends AbstractIT {
    private TestUser sahip;
    private Map<String, Object> gecerli;
    private String oturum;

    @BeforeEach
    void hazirla() {
        sahip = users.create();
        Long oda = rooms.create(sahip, RoomType.STUDY, RoomVisibility.PUBLIC, 5);
        gecerli = Map.of("title", "Çalışma", "roomId", oda, "focusMinutes", 25, "breakMinutes", 5,
                "rounds", 4, "status", "PLANNED");
        MvcTestResult yeni = send(POST, sahip, "/api/study-sessions", json(gecerli));
        assertThat(yeni).hasStatus(HttpStatus.CREATED);
        oturum = "/api/study-sessions/" + ((Number) read(yeni, "$.id")).longValue();
    }

    static Stream<Arguments> sinirlar() {
        return yontemlerle(
                Arguments.of("title", "", false),
                Arguments.of("title", "   ", false),
                Arguments.of("title", "\u2003\u3000", false),
                Arguments.of("title", "a".repeat(100), true),
                Arguments.of("title", "a".repeat(101), false),
                Arguments.of("focusMinutes", 0, false),
                Arguments.of("focusMinutes", 1, true),
                Arguments.of("focusMinutes", 180, true),
                Arguments.of("focusMinutes", 181, false),
                Arguments.of("breakMinutes", 0, false),
                Arguments.of("breakMinutes", 1, true),
                Arguments.of("breakMinutes", 60, true),
                Arguments.of("breakMinutes", 61, false),
                Arguments.of("rounds", 0, false),
                Arguments.of("rounds", 1, true),
                Arguments.of("rounds", 12, true),
                Arguments.of("rounds", 13, false));
    }

    @ParameterizedTest(name = "{0} {1}=\"{2}\" geçerli={3}")
    @MethodSource("sinirlar")
    void limit(String metot, String alan, Object deger, boolean kabul) {
        Map<String, Object> govde = new LinkedHashMap<>();
        if (!metot.equals("PATCH")) {
            govde.putAll(gecerli);
        }
        govde.put(alan, deger);

        MvcTestResult cevap = send(HttpMethod.valueOf(metot), sahip,
                metot.equals("POST") ? "/api/study-sessions" : oturum, json(govde));

        if (kabul) {
            assertThat(cevap).hasStatus(metot.equals("POST") ? HttpStatus.CREATED : HttpStatus.OK);
        } else {
            assertThat(cevap).hasStatus(HttpStatus.BAD_REQUEST);
            assertThat(cevap).bodyJson().extractingPath("$.fieldErrors[*].field").asArray().containsOnly(alan);
        }
    }

    private static Stream<Arguments> yontemlerle(Arguments... durumlar) {
        return Stream.of("POST", "PUT", "PATCH").flatMap(metot -> Stream.of(durumlar)
                .map(durum -> Arguments.of(metot, durum.get()[0], durum.get()[1], durum.get()[2])));
    }

    private static String json(Map<String, Object> govde) {
        return JsonMapper.shared().writeValueAsString(govde);
    }
}
