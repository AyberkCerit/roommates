package com.roommates.auth;

import java.util.Optional;

import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;

import com.roommates.auth.dto.LoginRequest;
import com.roommates.auth.dto.TokenResponse;
import com.roommates.common.security.TokenService;
import com.roommates.user.User;
import com.roommates.user.UserRepository;

@Service
public class AuthServiceImpl implements AuthService {
    private final AuthenticationManager kimlikDogrulayici;
    private final UserRepository kullaniciDeposu;
    private final TokenService tokenServisi;

    public AuthServiceImpl(AuthenticationManager kimlikDogrulayici,
                           UserRepository kullaniciDeposu,
                           TokenService tokenServisi) {
        this.kimlikDogrulayici = kimlikDogrulayici;
        this.kullaniciDeposu = kullaniciDeposu;
        this.tokenServisi = tokenServisi;
    }

    @Override
    public TokenResponse login(LoginRequest istek) {
        Authentication giris = kimlikDogrulayici.authenticate(
                UsernamePasswordAuthenticationToken.unauthenticated(istek.username(), istek.password()));

        Optional<User> bulunan = kullaniciDeposu.findByUsername(giris.getName());
        if (bulunan.isEmpty()) {
            throw new BadCredentialsException("Kullanıcı giriş sırasında silindi");
        }
        return tokenServisi.issue(bulunan.get());
    }
}
