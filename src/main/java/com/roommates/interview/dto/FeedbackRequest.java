package com.roommates.interview.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import com.roommates.common.validation.NullOrNotBlank;

/** Alıcı istekte yoktur: her zaman oturumun öbür katılımcısıdır. */
@JsonIgnoreProperties(ignoreUnknown = true)
public record FeedbackRequest(
        @NotNull @Min(1) @Max(5) Integer technical,
        @NotNull @Min(1) @Max(5) Integer communication,
        @NotNull @Min(1) @Max(5) Integer problemSolving,
        @NullOrNotBlank @Size(max = 2000) String comment
) {
    /** Puan ve yorum günlüğe yazılmaz; Spring istek nesnelerini ayrıntılı düzeyde yazar. */
    @Override
    public String toString() {
        return "FeedbackRequest[]";
    }
}
