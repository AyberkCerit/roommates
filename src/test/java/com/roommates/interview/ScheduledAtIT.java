package com.roommates.interview;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.HttpMethod.GET;
import static org.springframework.http.HttpMethod.PATCH;
import static org.springframework.http.HttpMethod.POST;
import static org.springframework.http.HttpMethod.PUT;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.roommates.room.RoomRole;
import com.roommates.room.RoomType;
import com.roommates.room.RoomVisibility;
import com.roommates.support.AbstractIT;
import com.roommates.support.TestUsers.TestUser;

/** {@code scheduledAt} saklanabilir hassasiyete indirilir ve DATETIME aralığında olmalıdır. */
class ScheduledAtIT extends AbstractIT {
    private static final String NANO = "2027-01-15T10:00:00.123456789Z";
    private static final String MIKRO = "2027-01-15T10:00:00.123456Z";

    private TestUser mulakatci;
    private TestUser aday;
    private Long oda;

    @BeforeEach
    void hazirla() {
        mulakatci = users.create();
        aday = users.create();
        oda = rooms.create(mulakatci, RoomType.INTERVIEW, RoomVisibility.PUBLIC, 2);
        rooms.addMember(oda, aday, RoomRole.MEMBER);
    }

    @Test
    void everyWrite_answersWithTheStoredValue() {
        MvcTestResult yeni = olustur(NANO);
        assertThat(yeni).hasStatus(HttpStatus.CREATED);
        String yol = "/api/interview-sessions/" + ((Number) read(yeni, "$.id")).longValue();
        assertZaman(yeni, MIKRO);
        assertZaman(send(GET, mulakatci, yol, null), MIKRO);

        assertZaman(send(PUT, mulakatci, yol, tamGovde("2027-02-01T08:00:00.000000999Z")), "2027-02-01T08:00:00Z");
        assertZaman(send(PATCH, mulakatci, yol, yalnizZaman(NANO)), MIKRO);
    }

    @ParameterizedTest
    @ValueSource(strings = {"+12000-01-01T00:00:00Z", "+10000-01-01T00:00:00Z", "0999-12-31T23:59:59Z",
            "-0100-01-01T00:00:00Z"})
    void outsideTheColumnRange_isRejected(String an) {
        MvcTestResult yeni = olustur(NANO);
        String yol = "/api/interview-sessions/" + ((Number) read(yeni, "$.id")).longValue();

        for (MvcTestResult cevap : new MvcTestResult[] {
                olustur(an),
                send(PUT, mulakatci, yol, tamGovde(an)),
                send(PATCH, mulakatci, yol, yalnizZaman(an))}) {
            assertThat(cevap).hasStatus(HttpStatus.BAD_REQUEST);
            assertThat(cevap).bodyJson().extractingPath("$.message")
                    .isEqualTo("scheduledAt 1000 ile 9999 yılları arasında olmalı");
        }
        assertZaman(send(GET, mulakatci, yol, null), MIKRO);
    }

    @ParameterizedTest
    @ValueSource(strings = {"1000-01-01T00:00:00Z", "2000-05-05T05:05:05Z", "9999-12-31T23:59:59.999999Z"})
    void theWholeRangeIncludingThePast_isAccepted(String an) {
        MvcTestResult yeni = olustur(an);

        assertThat(yeni).hasStatus(HttpStatus.CREATED);
        assertZaman(send(GET, mulakatci, "/api/interview-sessions/" + ((Number) read(yeni, "$.id")).longValue(),
                null), an);
    }

    private void assertZaman(MvcTestResult cevap, String beklenen) {
        assertThat(cevap.getResponse().getStatus()).isIn(200, 201);
        assertThat((String) read(cevap, "$.scheduledAt")).isEqualTo(beklenen);
    }

    private MvcTestResult olustur(String an) {
        return send(POST, mulakatci, "/api/interview-sessions", "{\"roomId\": " + oda + ", \"interviewerId\": "
                + mulakatci.id() + ", \"candidateId\": " + aday.id() + ", \"topic\": \"Java\", "
                + "\"category\": \"TECHNICAL\", \"scheduledAt\": \"" + an + "\"}");
    }

    private String tamGovde(String an) {
        return "{\"interviewerId\": " + mulakatci.id() + ", \"candidateId\": " + aday.id() + ", "
                + "\"topic\": \"Java\", \"category\": \"TECHNICAL\", \"questionRound1\": \"Soru\", "
                + "\"status\": \"SCHEDULED\", \"scheduledAt\": \"" + an + "\"}";
    }

    private String yalnizZaman(String an) {
        return "{\"scheduledAt\": \"" + an + "\"}";
    }
}
