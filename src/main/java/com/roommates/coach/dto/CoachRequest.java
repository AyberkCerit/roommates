package com.roommates.coach.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import com.roommates.coach.CoachLevel;

/** {@code focus} isteğe bağlıdır; boş metin verilmemiş sayılır. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record CoachRequest(
        @NotNull CoachLevel level,
        @Size(max = 300) String focus
) {
}
