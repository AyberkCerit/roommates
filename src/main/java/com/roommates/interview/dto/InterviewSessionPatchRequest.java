package com.roommates.interview.dto;

import java.time.Instant;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import jakarta.validation.constraints.Size;

import com.roommates.common.validation.NullOrNotBlank;
import com.roommates.interview.InterviewCategory;
import com.roommates.interview.InterviewStatus;

@JsonIgnoreProperties(ignoreUnknown = true)
public record InterviewSessionPatchRequest(
        Long id,
        Long roomId,
        Long interviewerId,
        Long candidateId,
        @NullOrNotBlank @Size(max = 100) String topic,
        InterviewCategory category,
        @NullOrNotBlank @Size(max = 500) String questionRound1,
        InterviewStatus status,
        Instant scheduledAt
) {
}
