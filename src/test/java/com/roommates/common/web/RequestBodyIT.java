package com.roommates.common.web;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.roommates.room.RoomType;
import com.roommates.room.RoomVisibility;
import com.roommates.support.AbstractIT;
import com.roommates.support.TestUsers;
import com.roommates.support.TestUsers.TestUser;

/** Gövdedeki değer sessizce başka bir şeye çevrilmez; okunamayan gövde 400'dür (§4.4). */
class RequestBodyIT extends AbstractIT {
    @ParameterizedTest
    @ValueSource(strings = {
            "{\"visibility\": 0}",
            "{\"type\": 1}",
            "{\"maxMembers\": 2.9}",
            "{\"maxMembers\": \"\"}",
            "{\"maxMembers\": \"7\"}"})
    void valueOfWrongType_isRefused_andRoomUnchanged(String govde) {
        TestUser sahip = users.create();
        Long oda = rooms.create(sahip, RoomType.WATCH, RoomVisibility.PRIVATE, 5);

        assertOkunamadi(send(HttpMethod.PATCH, sahip, "/api/rooms/" + oda, govde));

        MvcTestResult okunan = send(HttpMethod.GET, sahip, "/api/rooms/" + oda, null);
        assertThat((String) read(okunan, "$.visibility")).isEqualTo("PRIVATE");
        assertThat((Integer) read(okunan, "$.maxMembers")).isEqualTo(5);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "  "})
    void emptyExpiresAt_createsNoCode(String deger) {
        TestUser sahip = users.create();
        Long oda = rooms.create(sahip, RoomType.WATCH, RoomVisibility.PRIVATE, 5);
        String davetler = "/api/rooms/" + oda + "/invites";

        assertOkunamadi(send(HttpMethod.POST, sahip, davetler, "{\"expiresAt\": \"" + deger + "\"}"));

        assertThat((Integer) read(send(HttpMethod.GET, sahip, davetler, null), "$.totalElements")).isZero();
    }

    // Eşi olmayan vekil (surrogate) karakter UTF-8'e yazılamaz: parolada 500 veriyor, başka alanda "?" oluyordu.
    @Test
    void loneSurrogate_isRefusedInEveryTextField() {
        String ad = "vekil-" + System.nanoTime();
        TestUser sahip = users.create();

        assertOkunamadi(gonder("/api/auth/register", kayit(ad, "Parola.\\ud800abc")));
        assertOkunamadi(gonder("/api/auth/login",
                "{\"username\": \"" + sahip.username() + "\", \"password\": \"Parola.\\udc00abc\"}"));
        assertOkunamadi(send(HttpMethod.POST, sahip, "/api/rooms", oda("Bozuk \\ud800 ad")));
        assertOkunamadi(send(HttpMethod.PATCH, users.admin(), "/api/users/" + sahip.id(),
                "{\"roles\": [\"ROLE_\\ud800\"]}"));
    }

    @Test
    void surrogatePair_keepsWorking() {
        String ad = "emoji-" + System.nanoTime();
        String parola = "Parola.\\ud83d\\ude00";

        assertThat(gonder("/api/auth/register", kayit(ad, parola))).hasStatus(HttpStatus.CREATED);
        // Aynı parola kaçışsız yazılınca da geçer.
        assertThat(gonder("/api/auth/login",
                "{\"username\": \"" + ad + "\", \"password\": \"Parola.😀\"}")).hasStatus(HttpStatus.OK);
        MvcTestResult yeni = send(HttpMethod.POST, users.create(), "/api/rooms", oda("Film \\ud83c\\udfac Gecesi"));
        assertThat(yeni).hasStatus(HttpStatus.CREATED);
        assertThat((String) read(yeni, "$.name")).isEqualTo("Film 🎬 Gecesi");
    }

    private MvcTestResult gonder(String yol, String govde) {
        return mvc.post().uri(yol).contentType(MediaType.APPLICATION_JSON).content(govde).exchange();
    }

    private static String kayit(String ad, String parola) {
        return "{\"username\": \"" + ad + "\", \"email\": \"" + ad + "@example.com\", \"displayName\": \"Ad\", "
                + "\"password\": \"" + parola + "\"}";
    }

    private static String oda(String ad) {
        return "{\"name\": \"" + ad + "\", \"type\": \"WATCH\", \"visibility\": \"PUBLIC\", \"maxMembers\": 4}";
    }

    private static void assertOkunamadi(MvcTestResult sonuc) {
        assertThat(sonuc).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(sonuc).bodyJson().extractingPath("$.message").isEqualTo("İstek gövdesi okunamadı");
    }
}
