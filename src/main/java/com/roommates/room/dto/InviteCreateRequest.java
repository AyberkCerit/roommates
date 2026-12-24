package com.roommates.room.dto;

import java.time.Instant;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/** Gövde ve alan isteğe bağlıdır; süre verilmezse kod iptal edilene kadar geçerlidir. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record InviteCreateRequest(Instant expiresAt) {
}
