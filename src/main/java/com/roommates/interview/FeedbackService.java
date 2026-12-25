package com.roommates.interview;

import java.util.List;

import com.roommates.interview.dto.FeedbackRequest;
import com.roommates.interview.dto.FeedbackResponse;

/** Geri bildirim yalnız oturumun iki katılımcısına, her kayıt da yalnız veren ve alana açıktır (MUL-08). */
public interface FeedbackService {
    List<FeedbackResponse> findAll(Long sessionId, Long userId);

    FeedbackResponse findById(Long sessionId, Long feedbackId, Long userId);

    FeedbackResponse create(Long sessionId, FeedbackRequest request, Long userId);

    FeedbackResponse update(Long sessionId, Long feedbackId, FeedbackRequest request, Long userId);
}
