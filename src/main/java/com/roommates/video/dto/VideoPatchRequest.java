package com.roommates.video.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import com.roommates.common.validation.NullOrNotBlank;

@JsonIgnoreProperties(ignoreUnknown = true)
public record VideoPatchRequest(
        Long id,
        @Pattern(regexp = "[A-Za-z0-9_-]{11}", message = "11 karakterlik bir YouTube video kimliği olmalı")
        String youtubeVideoId,
        @NullOrNotBlank @Size(max = 200) String title,
        @Min(1) Integer position
) {
}
