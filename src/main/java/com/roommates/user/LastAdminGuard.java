package com.roommates.user;

import java.util.List;

import org.springframework.stereotype.Component;

import com.roommates.common.error.InvalidRequestException;

/** Etkin son ADMIN silinemez, devre dışı bırakılamaz ve rolünü kaybedemez. */
@Component
public class LastAdminGuard {
    private final UserRepository kullaniciDeposu;

    public LastAdminGuard(UserRepository kullaniciDeposu) {
        this.kullaniciDeposu = kullaniciDeposu;
    }

    /**
     * {@code userId} etkin bir yöneticiyse etkin yöneticilerin satırlarını artan numarayla kilitler ve başka
     * yoksa 400 üretir; değilse hiçbir şey kilitlemez. Aynı anda birbirini çıkaran iki istek böylece sıraya
     * girer. Kullanıcıyı yöneticilikten çıkaracak işlem bunu {@code READ_COMMITTED} transaction'ında, o
     * kullanıcıyı yüklemeden önce çağırır: kilitten sonraki sayım güncel olmalıdır.
     */
    public void requireAnotherAdmin(Long userId) {
        List<Long> yoneticiler = kullaniciDeposu.findEnabledIdsByRole(Role.ADMIN);
        if (!yoneticiler.contains(userId)) {
            return;
        }
        yoneticiler.forEach(kullaniciDeposu::findByIdForUpdate);
        if (kullaniciDeposu.findEnabledIdsByRole(Role.ADMIN).equals(List.of(userId))) {
            throw new InvalidRequestException("Etkin son yönetici silinemez, devre dışı bırakılamaz ve "
                    + "yönetici rolünü bırakamaz");
        }
    }
}
