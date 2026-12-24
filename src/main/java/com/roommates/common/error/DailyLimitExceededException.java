package com.roommates.common.error;

/** Kullanıcı o günkü koç hakkını bitirdi. */
public class DailyLimitExceededException extends RuntimeException {
    public DailyLimitExceededException(int limit) {
        super("Günlük " + limit + " koç önerisi sınırına ulaşıldı; sınır UTC gece yarısı yenilenir");
    }
}
