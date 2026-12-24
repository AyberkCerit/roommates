package com.roommates.common.security;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;

import com.roommates.user.Role;

public final class CurrentUser {
    private CurrentUser() {
    }

    /** Giriş yapan kullanıcının id'si; JWT girişinde kimliğin adı token'ın {@code sub} alanıdır. */
    public static Long id(Authentication auth) {
        return Long.valueOf(auth.getName());
    }

    public static boolean isAdmin(Authentication auth) {
        for (GrantedAuthority yetki : auth.getAuthorities()) {
            if (Role.ADMIN.equals(yetki.getAuthority())) {
                return true;
            }
        }
        return false;
    }
}
