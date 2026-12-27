package com.roommates.common.security;

import java.util.concurrent.Semaphore;
import java.util.function.Supplier;

import org.springframework.security.crypto.password.PasswordEncoder;

/**
 * Aynı anda en çok {@code limit} parola hesabı yapar; fazlası geliş sırasıyla bekler. Her Argon2 hesabı 16 MB
 * tutar: sınır olmasa birkaç yüz eşzamanlı giriş belleği bitirir. Bekleyen çağıran veritabanı bağlantısı veya
 * satır kilidi tutmamalıdır; bu yüzden parola transaction'dan önce hesaplanır.
 */
final class BoundedPasswordEncoder implements PasswordEncoder {
    private final PasswordEncoder kodlayici;
    private final Semaphore yerler;

    BoundedPasswordEncoder(PasswordEncoder kodlayici, int limit) {
        this.kodlayici = kodlayici;
        this.yerler = new Semaphore(limit, true);
    }

    @Override
    public String encode(CharSequence parola) {
        return sirayla(() -> kodlayici.encode(parola));
    }

    @Override
    public boolean matches(CharSequence parola, String ozet) {
        return sirayla(() -> kodlayici.matches(parola, ozet));
    }

    // Özetin yalnız başlığını okur; sıra beklemez.
    @Override
    public boolean upgradeEncoding(String ozet) {
        return kodlayici.upgradeEncoding(ozet);
    }

    private <T> T sirayla(Supplier<T> hesap) {
        yerler.acquireUninterruptibly();
        try {
            return hesap.get();
        } finally {
            yerler.release();
        }
    }
}
