package com.roommates.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.HttpMethod.PATCH;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.roommates.support.AbstractIT;
import com.roommates.support.TestUsers.TestUser;

/** PATCH'te gönderilen metin alanı boş veya yalnız boşluk olamaz. */
class UserPatchBlankIT extends AbstractIT {
    static Stream<Arguments> bosMetinler() {
        List<Arguments> durumlar = new ArrayList<>();
        for (String deger : List.of("", "        ")) {
            for (String alan : List.of("username", "password", "email", "displayName")) {
                durumlar.add(Arguments.of("/api/users/{id}", alan, deger));
            }
            durumlar.add(Arguments.of("/api/me", "email", deger));
            durumlar.add(Arguments.of("/api/me", "displayName", deger));
        }
        return durumlar.stream();
    }

    @ParameterizedTest
    @MethodSource("bosMetinler")
    void blankText_isRejected(String yol, String alan, String deger) {
        TestUser hedef = users.create();
        TestUser isteyen = yol.equals("/api/me") ? hedef : users.admin();

        MvcTestResult cevap = send(PATCH, isteyen, yol.replace("{id}", hedef.id().toString()),
                "{\"" + alan + "\": \"" + deger + "\"}");

        assertThat(cevap).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(cevap).bodyJson().extractingPath("$.fieldErrors[*].field").asArray().containsOnly(alan);
        assertThat(cevap).bodyJson().extractingPath("$.fieldErrors[*].message").asArray().contains("boş olamaz");
    }
}
