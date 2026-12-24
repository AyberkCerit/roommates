package com.roommates.coach.dto;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import com.roommates.coach.CoachLevel;

class CoachRequestToStringTest {

    /** Odak kullanıcı metnidir ve maskelenmeden önce bu nesnededir. */
    @Test
    void toString_hidesTheFocus() {
        assertThat(new CoachRequest(CoachLevel.ADVANCED, "ayse@example.com").toString())
                .contains("ADVANCED")
                .doesNotContain("ayse@example.com");
    }
}
