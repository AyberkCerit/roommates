package com.roommates.user;

/**
 * Hesabı HSP-10'a göre siler; kendi hesabını silen de yöneticinin sildiği de buradan geçer. Oda ve oturum
 * modüllerine uzanan uygulaması {@code account} paketindedir; bu paket onları bilmez. Yetki ve parola
 * denetlemez.
 */
public interface UserEraser {
    /** Kullanıcı yoksa 404. Açık bir transaction varsa {@code READ_COMMITTED} olmalıdır. */
    void erase(Long userId);
}
