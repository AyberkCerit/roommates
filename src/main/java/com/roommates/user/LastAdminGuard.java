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
     * {@code userId} yöneticiyse, devre dışı olsa da, bütün yöneticilerin satırlarını artan numarayla kilitler ve
     * ondan başka etkin yönetici yokken o etkinse 400 üretir; yönetici değilse hiçbir şey kilitlemez. Devre dışı
     * yönetici de kilitlenir ki denetimle silme arasında etkinleştirilemesin. Kullanıcıyı yöneticilikten
     * çıkaracak işlem bunu {@code READ_COMMITTED} transaction'ında, o kullanıcıyı yüklemeden önce çağırır:
     * kilitten sonraki sayım güncel olmalıdır.
     *
     * @return kullanıcı yönetici olduğu için kilitlendiyse {@code true}
     */
    public boolean requireAnotherAdmin(Long userId) {
        List<Long> yoneticiler = kullaniciDeposu.findIdsByRole(Role.ADMIN);
        if (!yoneticiler.contains(userId)) {
            return false;
        }
        yoneticiler.forEach(kullaniciDeposu::findByIdForUpdate);
        if (kullaniciDeposu.findEnabledIdsByRole(Role.ADMIN).equals(List.of(userId))) {
            throw new InvalidRequestException("Etkin son yönetici silinemez, devre dışı bırakılamaz ve "
                    + "yönetici rolünü bırakamaz");
        }
        return true;
    }
}
