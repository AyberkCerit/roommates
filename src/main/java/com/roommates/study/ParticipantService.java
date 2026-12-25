package com.roommates.study;

import com.roommates.study.dto.ParticipantListResponse;
import com.roommates.study.dto.ParticipantResponse;

public interface ParticipantService {
    /**
     * @param created {@code false} ise kullanıcı zaten bu oturumdaydı
     */
    record JoinResult(ParticipantResponse participant, boolean created) {
    }

    JoinResult join(Long sessionId, Long userId);

    ParticipantListResponse findAll(Long sessionId, Long userId);

    ParticipantResponse find(Long sessionId, Long targetId, Long userId);

    void leave(Long sessionId, Long targetId, Long userId);
}
