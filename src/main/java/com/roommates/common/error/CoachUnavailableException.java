package com.roommates.common.error;

/** Yerel dil modeline ulaşılamıyor, süre doldu ya da model kullanılabilir bir cevap üretemedi. */
public class CoachUnavailableException extends RuntimeException {
    private static final String MESAJ = "Mülakat koçu şu anda kullanılamıyor.";

    public CoachUnavailableException() {
        super(MESAJ);
    }

    /** Neden, model sunucusunun cevabını taşıyabilir; mesajı istemciye ve günlüğe yazılmaz. */
    public CoachUnavailableException(Throwable cause) {
        super(MESAJ, cause);
    }
}
