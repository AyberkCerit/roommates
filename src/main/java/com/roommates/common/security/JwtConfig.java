package com.roommates.common.security;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;

@Configuration
public class JwtConfig {
    static final String ISSUER = "roommates";

    // HS256 en az 256 bitlik anahtar ister.
    private static final int EN_AZ_BAYT = 32;

    private final SecretKey anahtar;

    public JwtConfig(@Value("${roommates.jwt.secret}") String gizliAnahtar) {
        byte[] baytlar = gizliAnahtar.getBytes(StandardCharsets.UTF_8);
        if (baytlar.length < EN_AZ_BAYT) {
            throw new IllegalStateException("JWT_SECRET en az " + EN_AZ_BAYT + " bayt olmalı, şu an "
                    + baytlar.length + " bayt. Üretmek için: openssl rand -base64 48");
        }
        this.anahtar = new SecretKeySpec(baytlar, "HmacSHA256");
    }

    @Bean
    public JwtEncoder jwtEncoder() {
        return NimbusJwtEncoder.withSecretKey(anahtar).algorithm(MacAlgorithm.HS256).build();
    }

    @Bean
    public JwtDecoder jwtDecoder(Clock saat) {
        // Token'ı üreten ve okuyan aynı sunucudur; varsayılan 60 saniyelik saat farkı payına gerek yok.
        JwtTimestampValidator sureDenetimi = new JwtTimestampValidator(Duration.ZERO);
        sureDenetimi.setClock(saat);
        sureDenetimi.setAllowEmptyExpiryClaim(false);

        // Kabul edilen tek algoritma HS256'dır; "none" veya başka algoritmalı token reddedilir.
        NimbusJwtDecoder cozucu = NimbusJwtDecoder.withSecretKey(anahtar).macAlgorithm(MacAlgorithm.HS256).build();
        cozucu.setJwtValidator(new DelegatingOAuth2TokenValidator<>(sureDenetimi, new JwtIssuerValidator(ISSUER)));
        return cozucu;
    }
}
