package com.roommates.study;

import java.time.Instant;

/** Oturum çalışmaya başladı; {@link StudyTimerRegistry} commit'ten sonra kaydeder. */
public record TimerStarted(Long sessionId, Long roomId, Instant startedAt, int focusMinutes, int breakMinutes,
                           int rounds) {
}
