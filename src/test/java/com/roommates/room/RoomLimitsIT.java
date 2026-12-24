package com.roommates.room;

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

import com.roommates.support.AbstractIT;
import com.roommates.support.TestUsers.TestUser;

/** Oda isteğinin alan sınırları: POST, PUT ve PATCH aynı kuralı uygular. */
class RoomLimitsIT extends AbstractIT {
    private static final Map<String, Object> GECERLI = Map.of(
            "name", "Sınır Odası", "type", "WATCH", "visibility", "PUBLIC", "maxMembers", 5);

    private TestUser sahip;
    private String oda;

    @BeforeEach
    void hazirla() {
        sahip = users.create();
        oda = "/api/rooms/" + rooms.create(sahip, RoomType.WATCH, RoomVisibility.PUBLIC, 5);
    }

    static Stream<Arguments> sinirlar() {
        return yontemlerle(
                Arguments.of("name", "", false),
                Arguments.of("name", "   ", false),
                Arguments.of("name", "a".repeat(100), true),
                Arguments.of("name", "a".repeat(101), false),
                Arguments.of("description", "a".repeat(500), true),
                Arguments.of("description", "a".repeat(501), false),
                Arguments.of("maxMembers", 1, false),
                Arguments.of("maxMembers", 2, true),
                Arguments.of("maxMembers", 50, true),
                Arguments.of("maxMembers", 51, false));
    }

    @ParameterizedTest(name = "{0} {1}=\"{2}\" geçerli={3}")
    @MethodSource("sinirlar")
    void limit(String metot, String alan, Object deger, boolean kabul) {
        Map<String, Object> govde = new LinkedHashMap<>();
        if (!metot.equals("PATCH")) {
            govde.putAll(GECERLI);
        }
        govde.put(alan, deger);

        MvcTestResult cevap = send(HttpMethod.valueOf(metot), sahip, metot.equals("POST") ? "/api/rooms" : oda,
                json(govde));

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
