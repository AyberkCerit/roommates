package com.roommates.common.security;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

import com.roommates.user.Role;
import com.roommates.user.User;
import com.roommates.user.UserRepository;

@Component
public class UserJwtAuthenticationConverter implements Converter<Jwt, AbstractAuthenticationToken> {
    private final UserRepository kullaniciDeposu;

    public UserJwtAuthenticationConverter(UserRepository kullaniciDeposu) {
        this.kullaniciDeposu = kullaniciDeposu;
    }

    @Override
    public AbstractAuthenticationToken convert(Jwt token) {
        Optional<User> bulunan = kullaniciDeposu.findByIdWithRoles(kullaniciIdsiniOku(token));
        if (bulunan.isEmpty() || !bulunan.get().isEnabled()) {
            throw new InvalidBearerTokenException("Token'ın kullanıcısı yok veya pasif");
        }

        List<GrantedAuthority> yetkiler = new ArrayList<>();
        for (Role rol : bulunan.get().getRoles()) {
            yetkiler.add(new SimpleGrantedAuthority(rol.getName()));
        }
        return new JwtAuthenticationToken(token, yetkiler);
    }

    private Long kullaniciIdsiniOku(Jwt token) {
        try {
            return Long.valueOf(token.getSubject());
        } catch (NumberFormatException hata) {
            throw new InvalidBearerTokenException("Token'ın sub alanı kullanıcı id'si değil", hata);
        }
    }
}
