package com.roommates.study.dto;

import java.time.Instant;

import com.roommates.study.StudyParticipant;

/** Kullanıcının bir oturumdaki son katılımı. */
public record ParticipantResponse(
        Long userId,
        String username,
        String displayName,
        Status status,
        Instant joinedAt,
        Instant leftAt
) {
    public enum Status {
        ACTIVE,
        LEFT
    }

    public static ParticipantResponse from(StudyParticipant katilim) {
        return new ParticipantResponse(
                katilim.getUser().getId(),
                katilim.getUser().getUsername(),
                katilim.getUser().getDisplayName(),
                katilim.getLeftAt() == null ? Status.ACTIVE : Status.LEFT,
                katilim.getJoinedAt(),
                katilim.getLeftAt());
    }
}
