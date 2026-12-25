package com.roommates.interview;

import java.util.List;
import java.util.Optional;

public interface FeedbackRepository {
    InterviewFeedback save(InterviewFeedback feedback);

    Optional<InterviewFeedback> findById(Long id);

    /** Oturumda {@code userId} kullanıcısının verdiği ve aldığı geri bildirimler, yazılma sırasıyla. */
    List<InterviewFeedback> findBySessionIdAndUserId(Long sessionId, Long userId);

    boolean existsBySessionIdAndAuthorId(Long sessionId, Long authorId);

    int deleteByRoomId(Long roomId);
}
