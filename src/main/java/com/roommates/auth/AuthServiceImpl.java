package com.roommates.auth;

import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;

import com.roommates.auth.dto.LoginRequest;
import com.roommates.auth.dto.TokenResponse;
import com.roommates.common.security.DatabaseUserDetails;
import com.roommates.common.security.TokenService;

@Service
public class AuthServiceImpl implements AuthService {
    private final AuthenticationManager kimlikDogrulayici;
    private final TokenService tokenServisi;

    public AuthServiceImpl(AuthenticationManager kimlikDogrulayici, TokenService tokenServisi) {
        this.kimlikDogrulayici = kimlikDogrulayici;
        this.tokenServisi = tokenServisi;
    }

    @Override
    public TokenResponse login(LoginRequest istek) {
        Authentication giris = kimlikDogrulayici.authenticate(
                UsernamePasswordAuthenticationToken.unauthenticated(istek.username(), istek.password()));

        // Ad bu arada başka hesaba geçmiş olabilir; kullanıcı adla yeniden aranmaz.
        DatabaseUserDetails dogrulanan = (DatabaseUserDetails) giris.getPrincipal();
        return tokenServisi.issue(dogrulanan.getId());
    }
}
