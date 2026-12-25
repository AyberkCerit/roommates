package com.roommates.message.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@JsonIgnoreProperties(ignoreUnknown = true)
public record MessageCreateRequest(
        @NotBlank @Size(max = 1000) String content
) {
    /** İçerik günlüğe yazılmaz. */
    @Override
    public String toString() {
        return "MessageCreateRequest";
    }
}
