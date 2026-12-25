package com.roommates.account.dto;

import java.time.Instant;

import com.roommates.common.web.PageResponse;
import com.roommates.interview.InterviewCategory;
import com.roommates.interview.dto.FeedbackResponse;

/**
 * Kullanıcının kendi geçmişi (HSP-08). İki liste aynı {@code page} ve {@code size} ile sayfalanır.
 *
 * @param totalFocusMinutes sayfanın değil bütün geçmişin odak süresi; saniyeler toplanır, sonra dakikaya çevrilir
 */
public record HistoryResponse(
        PageResponse<InterviewHistoryItem> interviews,
        PageResponse<StudyHistoryItem> studySessions,
        long totalFocusMinutes
) {
    /** Kullanıcının ilk turdaki rolü. */
    public enum InterviewRole {
        INTERVIEWER,
        CANDIDATE
    }

    /**
     * Tamamlanmış bir mülakat. Koçun metinleri burada yer almaz.
     *
     * @param givenFeedback    kullanıcının verdiği geri bildirim; yoksa {@code null}
     * @param receivedFeedback kullanıcıya verilen geri bildirim; yoksa {@code null}
     */
    public record InterviewHistoryItem(
            Long sessionId,
            String topic,
            InterviewCategory category,
            Instant scheduledAt,
            String roomName,
            InterviewRole role,
            String otherName,
            String questionRound1,
            String questionRound2,
            FeedbackResponse givenFeedback,
            FeedbackResponse receivedFeedback
    ) {
    }

    /**
     * Kullanıcının bir çalışma oturumundaki katılımı.
     *
     * @param joinedAt ilk katılış
     * @param leftAt   son ayrılış; hâlâ oturumdaysa {@code null}
     */
    public record StudyHistoryItem(
            String title,
            String roomName,
            Instant joinedAt,
            Instant leftAt,
            long focusMinutes
    ) {
    }
}
