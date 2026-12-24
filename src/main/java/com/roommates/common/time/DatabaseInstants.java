package com.roommates.common.time;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import com.roommates.common.error.InvalidRequestException;

/** İstemciden gelen anları {@code DATETIME(6)} sütununa uygun hale getirir. */
public final class DatabaseInstants {
    private static final Instant EN_ERKEN = Instant.parse("1000-01-01T00:00:00Z");
    private static final Instant SINIR = Instant.parse("+10000-01-01T00:00:00Z");

    private DatabaseInstants() {
    }

    /**
     * Saklanacak hassasiyete indirilen an; cevapta görünen değer sonraki okumada değişmez.
     *
     * @param field hata mesajında geçen alan adı
     * @throws InvalidRequestException yıl 1000-9999 dışındaysa
     */
    public static Instant toStorable(Instant value, String field) {
        Instant an = value.truncatedTo(ChronoUnit.MICROS);
        if (an.isBefore(EN_ERKEN) || !an.isBefore(SINIR)) {
            throw new InvalidRequestException(field + " 1000 ile 9999 yılları arasında olmalı");
        }
        return an;
    }
}
