package com.roommates.room;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.Base64;
import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import com.roommates.room.dto.InviteResponse;

class InviteCodeTest {
    private static final Instant AN = Instant.parse("2026-12-24T12:00:00Z");

    @Test
    void generate_is128BitsInUrlSafeForm() {
        String kod = InviteCode.generate();

        assertThat(kod).matches("[A-Za-z0-9_-]{22}");
        assertThat(Base64.getUrlDecoder().decode(kod)).hasSize(16);
        assertThat(InviteCode.isWellFormed(kod)).isTrue();
    }

    @Test
    void generate_doesNotRepeat() {
        Set<String> kodlar = new HashSet<>();
        for (int i = 0; i < 1000; i++) {
            kodlar.add(InviteCode.generate());
        }

        assertThat(kodlar).hasSize(1000);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "kisa", "AAAAAAAAAAAAAAAAAAAAAA ", "AAAAAAAAAAAAAAAAAAAAA+",
            "şşşşşşşşşşşşşşşşşşşşşş"})
    void isWellFormed_rejectsOtherText(String metin) {
        assertThat(InviteCode.isWellFormed(metin)).isFalse();
    }

    @Test
    void invite_expiresAtTheGivenInstant() {
        RoomInvite davet = new RoomInvite(null, null, InviteCode.generate(), AN, AN.minusSeconds(60));

        assertThat(davet.isValidAt(AN.minusNanos(1000))).isTrue();
        assertThat(davet.isValidAt(AN)).isFalse();
        assertThat(davet.isValidAt(AN.plusSeconds(1))).isFalse();
    }

    @Test
    void invite_withoutExpiryIsValidUntilRevoked() {
        RoomInvite davet = new RoomInvite(null, null, InviteCode.generate(), null, AN);
        assertThat(davet.isValidAt(AN.plusSeconds(1_000_000_000))).isTrue();

        davet.revoke();

        assertThat(davet.isValidAt(AN)).isFalse();
    }

    @Test
    void response_toStringHidesTheCode() {
        String kod = InviteCode.generate();

        assertThat(new InviteResponse(1L, kod, AN, false, AN).toString()).doesNotContain(kod);
    }
}
