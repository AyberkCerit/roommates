package com.roommates.user;

import java.util.Optional;

import org.springframework.stereotype.Component;

import com.roommates.common.error.ConflictException;

/**
 * Kullanıcı adı ve e-posta benzersizliğinin kullanıcı, kayıt ve hesap servislerince paylaşılan denetimi.
 * Aynı anda gelen iki isteği burası ayıramaz; son güvence veritabanındaki benzersiz indekslerdir.
 */
@Component
public class UserUniqueness {
    private final UserRepository kullaniciDeposu;

    public UserUniqueness(UserRepository kullaniciDeposu) {
        this.kullaniciDeposu = kullaniciDeposu;
    }

    /** {@code haricId}, adın sahibi sayılmayacak hesaptır; yeni kayıtta null verilir. */
    public void checkUsername(String username, Long haricId) {
        Optional<User> bulunan = kullaniciDeposu.findByUsername(username);
        if (bulunan.isPresent() && !bulunan.get().getId().equals(haricId)) {
            throw new ConflictException("Kullanıcı adı zaten kullanılıyor");
        }
    }

    public void checkEmail(String email, Long haricId) {
        Optional<User> bulunan = kullaniciDeposu.findByEmail(email);
        if (bulunan.isPresent() && !bulunan.get().getId().equals(haricId)) {
            throw new ConflictException("E-posta zaten kullanılıyor");
        }
    }
}
