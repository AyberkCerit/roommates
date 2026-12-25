package com.roommates.study;

import java.time.Instant;
import java.util.List;

/**
 * Bir kullanıcının bir oturumdaki katılımlarının özeti.
 *
 * @param lastLeave    kullanıcı hâlâ oturumdaysa {@code null}
 * @param focusSeconds odak evreleriyle kesişen süre (CAL-12)
 */
public record StudyAttendance(Instant firstJoin, Instant lastLeave, long focusSeconds) {

    /**
     * @param session başlamış oturum
     * @param rows    bir kullanıcının bu oturumdaki katılımları, en az bir tane
     * @param now     süren oturumun ve açık katılımın sayıldığı an
     */
    public static StudyAttendance of(StudySession session, List<StudyParticipant> rows, Instant now) {
        Instant ilk = rows.stream().map(StudyParticipant::getJoinedAt).min(Instant::compareTo).orElseThrow();
        boolean suruyor = rows.stream().anyMatch(katilim -> katilim.getLeftAt() == null);
        Instant son = suruyor ? null
                : rows.stream().map(StudyParticipant::getLeftAt).max(Instant::compareTo).orElseThrow();

        Instant bitis = now;
        if (session.getStatus() == StudySessionStatus.FINISHED) {
            // Eski biten oturumlarda bitiş anı yazılmamıştır.
            bitis = session.getFinishedAt() != null ? session.getFinishedAt() : session.scheduledEnd();
        }
        List<StudyClock.Interval> araliklar = rows.stream()
                .map(katilim -> new StudyClock.Interval(katilim.getJoinedAt(),
                        katilim.getLeftAt() != null ? katilim.getLeftAt() : now))
                .toList();
        long saniye = StudyClock.focusSeconds(session.getStartedAt(), session.getFocusMinutes(),
                session.getBreakMinutes(), session.getRounds(), bitis, araliklar);
        return new StudyAttendance(ilk, son, saniye);
    }
}
