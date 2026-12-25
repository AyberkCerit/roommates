package com.roommates.study.dto;

import java.util.List;

import com.roommates.study.StudyPhase;

/**
 * @param phase oturumun ortak evresi; oturum RUNNING değilse {@code null}
 */
public record ParticipantListResponse(StudyPhase phase, List<ParticipantResponse> participants) {
}
