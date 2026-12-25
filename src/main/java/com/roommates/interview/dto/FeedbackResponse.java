package com.roommates.interview.dto;

import java.time.Instant;

import com.roommates.interview.InterviewFeedback;
import com.roommates.user.User;

public record FeedbackResponse(
        Long id,
        Long sessionId,
        Long authorId,
        String authorName,
        Long receiverId,
        String receiverName,
        int technical,
        int communication,
        int problemSolving,
        String comment,
        Instant createdAt,
        Instant editedAt
) {
    private static final String SILINMIS_KISI = "Silinmiş kullanıcı";

    public static FeedbackResponse from(InterviewFeedback geriBildirim) {
        User yazar = geriBildirim.getAuthor();
        User alici = geriBildirim.getReceiver();
        return new FeedbackResponse(geriBildirim.getId(), geriBildirim.getSession().getId(),
                kimlik(yazar), ad(yazar), kimlik(alici), ad(alici),
                geriBildirim.getTechnical(), geriBildirim.getCommunication(), geriBildirim.getProblemSolving(),
                geriBildirim.getComment(), geriBildirim.getCreatedAt(), geriBildirim.getEditedAt());
    }

    private static Long kimlik(User kisi) {
        return kisi == null ? null : kisi.getId();
    }

    private static String ad(User kisi) {
        return kisi == null ? SILINMIS_KISI : kisi.getDisplayName();
    }

    /** Puan ve yorum günlüğe yazılmaz; Spring cevap nesnelerini ayrıntılı düzeyde yazar. */
    @Override
    public String toString() {
        return "FeedbackResponse[id=" + id + "]";
    }
}
