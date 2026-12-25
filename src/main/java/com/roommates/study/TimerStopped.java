package com.roommates.study;

/** Çalışan oturum bitti veya silindi; {@link StudyTimerRegistry} commit'ten sonra kaydı çıkarır. */
public record TimerStopped(Long sessionId) {
}
