package com.roommates.room;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.HttpMethod.GET;
import static org.springframework.http.HttpMethod.POST;

import java.io.UnsupportedEncodingException;
import java.net.URI;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.roommates.support.AbstractIT;
import com.roommates.support.TestUsers.TestUser;

/** Üyelik ve davet 201 cevaplarının {@code Location} adresleri okunabilir. */
class SingleReadIT extends AbstractIT {
    private static final long OLMAYAN = 999_999_999L;

    private TestUser sahip;
    private Long oda;

    @BeforeEach
    void hazirla() {
        sahip = users.create();
        oda = rooms.create(sahip, RoomType.WATCH, RoomVisibility.PRIVATE, 5);
    }

    @Test
    void member_locationReturnsTheSameBody() throws UnsupportedEncodingException {
        Long acikOda = rooms.create(sahip, RoomType.WATCH, RoomVisibility.PUBLIC, 5);
        TestUser yeni = users.create();

        MvcTestResult katilma = send(POST, yeni, "/api/rooms/" + acikOda + "/members", null);

        assertSameBodyAtLocation(katilma, sahip);
    }

    @Test
    void member_isVisibleToMembersOnly() {
        TestUser disaridan = users.create();
        String yol = "/api/rooms/" + oda + "/members/";

        assertThat(send(GET, disaridan, yol + sahip.id(), null)).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(send(GET, users.admin(), yol + sahip.id(), null)).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(send(GET, sahip, yol + disaridan.id(), null)).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(send(GET, sahip, yol + OLMAYAN, null)).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(send(GET, sahip, "/api/rooms/" + OLMAYAN + "/members/" + sahip.id(), null))
                .hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void invite_locationReturnsTheSameBody() throws UnsupportedEncodingException {
        MvcTestResult davet = send(POST, sahip, "/api/rooms/" + oda + "/invites", null);

        assertSameBodyAtLocation(davet, sahip);
    }

    @Test
    void invite_isForOwnerAndModeratorOfItsOwnRoom() {
        TestUser moderator = users.create();
        TestUser uye = users.create();
        rooms.addMember(oda, moderator, RoomRole.MODERATOR);
        rooms.addMember(oda, uye, RoomRole.MEMBER);
        Long baskaOda = rooms.create(sahip, RoomType.WATCH, RoomVisibility.PRIVATE, 5);
        long davet = ((Number) read(send(POST, sahip, "/api/rooms/" + oda + "/invites", null), "$.id"))
                .longValue();
        String yol = "/api/rooms/" + oda + "/invites/";

        assertThat(send(GET, moderator, yol + davet, null)).hasStatus(HttpStatus.OK);
        assertThat(send(GET, uye, yol + davet, null)).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(send(GET, users.create(), yol + davet, null)).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(send(GET, sahip, "/api/rooms/" + baskaOda + "/invites/" + davet, null))
                .hasStatus(HttpStatus.NOT_FOUND);
        assertThat(send(GET, sahip, yol + OLMAYAN, null)).hasStatus(HttpStatus.NOT_FOUND);
    }

    private void assertSameBodyAtLocation(MvcTestResult olusan, TestUser okuyan)
            throws UnsupportedEncodingException {
        assertThat(olusan).hasStatus(HttpStatus.CREATED);
        String adres = olusan.getResponse().getHeader(HttpHeaders.LOCATION);

        MvcTestResult okunan = send(GET, okuyan, URI.create(adres).getPath(), null);

        assertThat(okunan).hasStatus(HttpStatus.OK);
        assertThat(okunan.getResponse().getContentAsString())
                .isEqualTo(olusan.getResponse().getContentAsString());
    }
}
