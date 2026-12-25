package com.roommates.interview;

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

import com.roommates.room.RoomRole;
import com.roommates.room.RoomType;
import com.roommates.room.RoomVisibility;
import com.roommates.support.AbstractIT;
import com.roommates.support.TestUsers.TestUser;

/** Mülakat oturumu isteğinin alan sınırları: POST, PUT ve PATCH aynı kuralı uygular. */
class InterviewLimitsIT extends AbstractIT {
    private TestUser mulakatci;
    private Map<String, Object> gecerli;
    private String oturum;

    @BeforeEach
    void hazirla() {
        mulakatci = users.create();
        TestUser aday = users.create();
        Long oda = rooms.create(mulakatci, RoomType.INTERVIEW, RoomVisibility.PUBLIC, 2);
        rooms.addMember(oda, aday, RoomRole.MEMBER);
        gecerli = Map.of("roomId", oda, "interviewerId", mulakatci.id(), "candidateId", aday.id(),
                "topic", "Java", "category", "TECHNICAL", "questionRound1", "Soru", "status", "SCHEDULED",
                "scheduledAt", "2027-01-15T10:00:00Z");
        MvcTestResult yeni = send(POST, mulakatci, "/api/interview-sessions", json(gecerli));
        assertThat(yeni).hasStatus(HttpStatus.CREATED);
        oturum = "/api/interview-sessions/" + ((Number) read(yeni, "$.id")).longValue();
    }

    static Stream<Arguments> sinirlar() {
        // POST soruyu istemciden almaz.
        return Stream.concat(
                yontemlerle(Stream.of("POST", "PUT", "PATCH"),
                        Arguments.of("topic", "", false),
                        Arguments.of("topic", "   ", false),
                        Arguments.of("topic", "a".repeat(100), true),
                        Arguments.of("topic", "a".repeat(101), false)),
                yontemlerle(Stream.of("PUT", "PATCH"),
                        Arguments.of("questionRound1", "", false),
                        Arguments.of("questionRound1", "   ", false),
                        Arguments.of("questionRound1", "a".repeat(500), true),
                        Arguments.of("questionRound1", "a".repeat(501), false)));
    }

    @ParameterizedTest(name = "{0} {1}=\"{2}\" geçerli={3}")
    @MethodSource("sinirlar")
    void limit(String metot, String alan, Object deger, boolean kabul) {
        Map<String, Object> govde = new LinkedHashMap<>();
        if (!metot.equals("PATCH")) {
            govde.putAll(gecerli);
        }
        govde.put(alan, deger);

        MvcTestResult cevap = send(HttpMethod.valueOf(metot), mulakatci,
                metot.equals("POST") ? "/api/interview-sessions" : oturum, json(govde));

        if (kabul) {
            assertThat(cevap).hasStatus(metot.equals("POST") ? HttpStatus.CREATED : HttpStatus.OK);
        } else {
            assertThat(cevap).hasStatus(HttpStatus.BAD_REQUEST);
            assertThat(cevap).bodyJson().extractingPath("$.fieldErrors[*].field").asArray().containsOnly(alan);
        }
    }

    private static Stream<Arguments> yontemlerle(Stream<String> metotlar, Arguments... durumlar) {
        return metotlar.flatMap(metot -> Stream.of(durumlar)
                .map(durum -> Arguments.of(metot, durum.get()[0], durum.get()[1], durum.get()[2])));
    }

    private static String json(Map<String, Object> govde) {
        return JsonMapper.shared().writeValueAsString(govde);
    }
}
