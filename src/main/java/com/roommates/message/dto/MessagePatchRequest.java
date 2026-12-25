package com.roommates.message.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** {@code content} değiştirilebilen tek alandır; bu yüzden PATCH'te de zorunludur. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record MessagePatchRequest(
        Long id,
        @NotBlank @Size(max = 1000) String content
) {
    /** İçerik günlüğe yazılmaz. */
    @Override
    public String toString() {
        return "MessagePatchRequest[id=" + id + "]";
    }
}
