package com.roommates.common.security;

import org.springframework.security.core.Authentication;

public final class CurrentUser {
    private CurrentUser() {
    }

    /** Giriş yapan kullanıcının id'si; JWT girişinde kimliğin adı token'ın {@code sub} alanıdır. */
    public static Long id(Authentication auth) {
        return Long.valueOf(auth.getName());
    }
}
