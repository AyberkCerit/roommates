package com.roommates.coach;

/** Yerel dil modeline ulaşılamıyor. */
public class CoachUnavailableException extends RuntimeException {
    public CoachUnavailableException(Throwable cause) {
        super("Mülakat koçu şu anda kullanılamıyor.", cause);
    }
}
