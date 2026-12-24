package com.roommates.common.security;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

import com.roommates.auth.dto.TokenResponse;
import com.roommates.user.User;

@Service
public class TokenService {
    private final JwtEncoder tokenUretici;
    private final Clock saat;
    private final Duration sure;

    public TokenService(JwtEncoder tokenUretici,
                        Clock saat,
                        @Value("${roommates.jwt.ttl-minutes}") long sureDakika) {
        this.tokenUretici = tokenUretici;
        this.saat = saat;
        this.sure = Duration.ofMinutes(sureDakika);
    }

    /** Token yalnız kullanıcının id'sini taşır; ad ve roller değişebildiği için her istekte veritabanından okunur. */
    public TokenResponse issue(User user) {
        Instant simdi = Instant.now(saat);
        JwtClaimsSet icerik = JwtClaimsSet.builder()
                .issuer(JwtConfig.ISSUER)
                .subject(user.getId().toString())
                .issuedAt(simdi)
                .expiresAt(simdi.plus(sure))
                .build();
        JwsHeader baslik = JwsHeader.with(MacAlgorithm.HS256).build();

        String token = tokenUretici.encode(JwtEncoderParameters.from(baslik, icerik)).getTokenValue();
        return new TokenResponse(token, "Bearer", sure.toSeconds());
    }
}
