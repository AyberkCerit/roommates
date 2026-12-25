package com.roommates.common.event;

/** {@code SESSION_CHANGED}: bu oturum açıldı, değişti ya da silindi; türüne göre yeniden okunur. */
public record SessionChanged(Long sessionId, Kind kind) {
    public enum Kind {
        STUDY,
        INTERVIEW
    }
}
