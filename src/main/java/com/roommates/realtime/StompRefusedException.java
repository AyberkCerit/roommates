package com.roommates.realtime;

/** İstemcinin karesi reddedildi; mesaj ERROR karesinde istemciye gider, iç ayrıntı taşımaz. */
class StompRefusedException extends RuntimeException {
    static final String KIMLIK_GEREKLI = "Kimlik doğrulaması gerekli";
    static final String TOKEN_GECERSIZ = "Token geçersiz veya süresi dolmuş";
    static final String IZIN_YOK = "Bu işleme izin verilmiyor";

    StompRefusedException(String mesaj) {
        super(mesaj);
    }
}
