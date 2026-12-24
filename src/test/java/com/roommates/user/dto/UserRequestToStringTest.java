package com.roommates.user.dto;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;

import org.junit.jupiter.api.Test;

class UserRequestToStringTest {
    private static final String PAROLA = "Gizli.2026!";
    private static final String EPOSTA = "gizli@example.com";

    @Test
    void toString_hidesPasswordAndEmail() {
        Set<String> roller = Set.of("ROLE_USER");

        assertThat(new Object[] {
                new UserCreateRequest("ali", PAROLA, EPOSTA, "Ali", roller, true),
                new UserUpdateRequest("ali", PAROLA, EPOSTA, "Ali", roller, true),
                new UserPatchRequest(null, "ali", PAROLA, EPOSTA, "Ali", roller, true)
        }).allSatisfy(istek -> assertThat(istek.toString())
                .contains("ali")
                .doesNotContain(PAROLA, EPOSTA));
    }
}
