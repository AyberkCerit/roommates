package com.roommates.interview.dto;

import java.time.Instant;

import com.roommates.interview.InterviewCategory;
import com.roommates.interview.InterviewSession;
import com.roommates.interview.InterviewStatus;
import com.roommates.user.User;

public record InterviewSessionResponse(
        Long id,
        Long roomId,
        Long interviewerId,
        String interviewerUsername,
        Long candidateId,
        String candidateUsername,
        String topic,
        InterviewCategory category,
        String questionRound1,
        String questionRound2,
        InterviewStatus status,
        Instant scheduledAt
) {
    private static final String SILINMIS_KISI = "Silinmiş kullanıcı";

    public static InterviewSessionResponse from(InterviewSession mulakat) {
        User mulakatci = mulakat.getInterviewer();
        User aday = mulakat.getCandidate();
        return new InterviewSessionResponse(
                mulakat.getId(),
                mulakat.getRoom().getId(),
                kimlik(mulakatci),
                kullaniciAdi(mulakatci),
                kimlik(aday),
                kullaniciAdi(aday),
                mulakat.getTopic(),
                mulakat.getCategory(),
                mulakat.getQuestionRound1(),
                mulakat.getQuestionRound2(),
                mulakat.getStatus(),
                mulakat.getScheduledAt());
    }

    private static Long kimlik(User kisi) {
        return kisi == null ? null : kisi.getId();
    }

    private static String kullaniciAdi(User kisi) {
        return kisi == null ? SILINMIS_KISI : kisi.getUsername();
    }
}
