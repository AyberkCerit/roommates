package com.roommates.video;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.HttpMethod.POST;

import java.util.LinkedHashMap;
import java.util.List;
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

/** Video isteğinin alan sınırları: POST, PUT ve PATCH aynı kuralı uygular. */
class VideoLimitsIT extends AbstractIT {
    private static final Map<String, Object> GECERLI = Map.of(
            "youtubeVideoId", "dQw4w9WgXcQ", "title", "Video", "position", 1);

    private TestUser sahip;
    private String kuyruk;
    private String video;

    @BeforeEach
    void hazirla() {
        sahip = users.create();
        kuyruk = "/api/rooms/" + rooms.create(sahip, RoomType.WATCH, RoomVisibility.PUBLIC, 5) + "/videos";
        MvcTestResult yeni = send(POST, sahip, kuyruk, json(GECERLI));
        assertThat(yeni).hasStatus(HttpStatus.CREATED);
        video = kuyruk + "/" + ((Number) read(yeni, "$.id")).longValue();
    }

    static Stream<Arguments> sinirlar() {
        return yontemlerle(
                Arguments.of("title", "", false),
                Arguments.of("title", "   ", false),
                Arguments.of("youtubeVideoId", "", false),
                Arguments.of("youtubeVideoId", "           ", false),
                Arguments.of("youtubeVideoId", "abcDEF12_-9", true),
                Arguments.of("youtubeVideoId", "abcDEF1234", false),
                Arguments.of("youtubeVideoId", "abcDEF123456", false),
                Arguments.of("youtubeVideoId", "abcDEF1234!", false),
                Arguments.of("title", "a", true),
                Arguments.of("title", "a".repeat(200), true),
                Arguments.of("title", "a".repeat(201), false));
    }

    @ParameterizedTest(name = "{0} {1}=\"{2}\" geçerli={3}")
    @MethodSource("sinirlar")
    void limit(String metot, String alan, Object deger, boolean gecerli) {
        Map<String, Object> govde = new LinkedHashMap<>();
        if (!metot.equals("PATCH")) {
            govde.putAll(GECERLI);
        }
        govde.put(alan, deger);

        MvcTestResult cevap = send(HttpMethod.valueOf(metot), sahip, metot.equals("POST") ? kuyruk : video,
                json(govde));

        if (gecerli) {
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
