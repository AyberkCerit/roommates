package com.roommates.common.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

import com.roommates.auth.dto.TokenResponse;
import com.roommates.user.User;

class TokenServiceTest {
    // HS512 denemesi için 64 bayt.
    private static final String ANAHTAR = "0123456789abcdef".repeat(4);
    private static final Instant SIMDI = Instant.parse("2026-12-24T10:00:00Z");
    private static final Duration SURE = Duration.ofMinutes(60);

    private final JwtConfig ayar = new JwtConfig(ANAHTAR);

    @Test
    void issue_writesOnlyIdentityIssuerAndLifetime() {
        TokenResponse cevap = tokenUret();

        assertThat(cevap.tokenType()).isEqualTo("Bearer");
        assertThat(cevap.expiresInSeconds()).isEqualTo(3600);

        Jwt token = cozucu(SIMDI).decode(cevap.accessToken());
        assertThat(token.getSubject()).isEqualTo("42");
        assertThat(token.getClaimAsString("iss")).isEqualTo("roommates");
        assertThat(token.getIssuedAt()).isEqualTo(SIMDI);
        assertThat(token.getExpiresAt()).isEqualTo(SIMDI.plus(SURE));
        assertThat(token.getClaims()).containsOnlyKeys("iss", "sub", "iat", "exp");
        assertThat(token.getHeaders()).containsEntry("alg", "HS256");
    }

    @Test
    void decoder_readsExpiryFromInjectedClockWithoutTolerance() {
        String token = tokenUret().accessToken();

        assertThatCode(() -> cozucu(SIMDI.plus(SURE).minusSeconds(1)).decode(token)).doesNotThrowAnyException();
        assertThatThrownBy(() -> cozucu(SIMDI.plus(SURE).plusSeconds(1)).decode(token))
                .isInstanceOf(JwtException.class);
    }

    @Test
    void decoder_rejectsForeignIssuerAndMissingExpiry() {
        JwtClaimsSet baskaYayinci = JwtClaimsSet.builder().issuer("baskasi").subject("42")
                .issuedAt(SIMDI).expiresAt(SIMDI.plus(SURE)).build();
        JwtClaimsSet suresiz = JwtClaimsSet.builder().issuer("roommates").subject("42").issuedAt(SIMDI).build();

        assertReddedilir(imzala(ayar.jwtEncoder(), baskaYayinci));
        assertReddedilir(imzala(ayar.jwtEncoder(), suresiz));
    }

    @Test
    void decoder_rejectsOtherAlgorithmAndOtherKey() {
        JwtClaimsSet gecerli = JwtClaimsSet.builder().issuer("roommates").subject("42")
                .issuedAt(SIMDI).expiresAt(SIMDI.plus(SURE)).build();
        SecretKeySpec ayniAnahtar = new SecretKeySpec(ANAHTAR.getBytes(StandardCharsets.UTF_8), "HmacSHA512");
        JwtEncoder hs512 = NimbusJwtEncoder.withSecretKey(ayniAnahtar).algorithm(MacAlgorithm.HS512).build();
        JwtEncoder baskaAnahtar = new JwtConfig(ANAHTAR.toUpperCase()).jwtEncoder();

        assertThatCode(() -> cozucu(SIMDI).decode(imzala(ayar.jwtEncoder(), gecerli))).doesNotThrowAnyException();
        assertReddedilir(imzala(hs512, gecerli));
        assertReddedilir(imzala(baskaAnahtar, gecerli));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "   ", "otuz-bir-baytlik-anahtar-123456"})
    void missingOrShortSecret_stopsStartupWithReason(String kisaAnahtar) {
        assertThatThrownBy(() -> new JwtConfig(kisaAnahtar))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("JWT_SECRET")
                .hasMessageContaining("32")
                .hasMessageNotContaining("otuz-bir");
    }

    private TokenResponse tokenUret() {
        User kullanici = mock(User.class);
        when(kullanici.getId()).thenReturn(42L);
        return new TokenService(ayar.jwtEncoder(), sabitSaat(SIMDI), SURE.toMinutes()).issue(kullanici);
    }

    private JwtDecoder cozucu(Instant an) {
        return ayar.jwtDecoder(sabitSaat(an));
    }

    private void assertReddedilir(String token) {
        assertThatThrownBy(() -> cozucu(SIMDI).decode(token)).isInstanceOf(JwtException.class);
    }

    private static String imzala(JwtEncoder uretici, JwtClaimsSet icerik) {
        return uretici.encode(JwtEncoderParameters.from(icerik)).getTokenValue();
    }

    private static Clock sabitSaat(Instant an) {
        return Clock.fixed(an, ZoneOffset.UTC);
    }
}
