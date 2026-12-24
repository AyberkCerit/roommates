package com.roommates.room;

import java.security.SecureRandom;
import java.util.Base64;
import java.util.regex.Pattern;

/** Davet kodu: 128 rastgele bit, URL'de taşınabilir biçimde (base64url, 22 karakter). */
public final class InviteCode {
    static final int UZUNLUK = 22;
    private static final int BAYT_SAYISI = 16;
    private static final Pattern BICIM = Pattern.compile("[A-Za-z0-9_-]{" + UZUNLUK + "}");
    private static final SecureRandom RASTGELE = new SecureRandom();

    private InviteCode() {
    }

    public static String generate() {
        byte[] baytlar = new byte[BAYT_SAYISI];
        RASTGELE.nextBytes(baytlar);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(baytlar);
    }

    /**
     * Metin bir kod olabilir mi? Veritabanına yalnız böyle metinler sorulur: MySQL karşılaştırmada sondaki
     * boşlukları yok sayar, ASCII dışı metni ise hata sayar.
     */
    static boolean isWellFormed(String text) {
        return text != null && BICIM.matcher(text).matches();
    }
}
