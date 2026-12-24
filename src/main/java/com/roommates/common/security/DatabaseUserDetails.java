package com.roommates.common.security;

import java.util.Collection;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.userdetails.User;

/** Parolası denetlenen hesabın id'sini de taşır; token bu id'ye yazılır. */
public class DatabaseUserDetails extends User {
    private final Long id;

    public DatabaseUserDetails(Long id, String kullaniciAdi, String parola, boolean aktifMi,
                               Collection<? extends GrantedAuthority> yetkiler) {
        super(kullaniciAdi, parola, aktifMi, true, true, true, yetkiler);
        this.id = id;
    }

    public Long getId() {
        return id;
    }
}
