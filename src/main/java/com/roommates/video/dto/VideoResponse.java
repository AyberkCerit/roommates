package com.roommates.video.dto;

import java.time.Instant;

import com.roommates.video.VideoQueueItem;

public record VideoResponse(
        Long id,
        Long roomId,
        String youtubeVideoId,
        String title,
        Integer position,
        Instant addedAt,
        String addedByUsername
) {
    private static final String SILINMIS_KISI = "Silinmiş kullanıcı";

    public static VideoResponse from(VideoQueueItem video) {
        return new VideoResponse(
                video.getId(),
                video.getRoom().getId(),
                video.getYoutubeVideoId(),
                video.getTitle(),
                video.getPosition(),
                video.getAddedAt(),
                video.getAddedBy() == null ? SILINMIS_KISI : video.getAddedBy().getUsername());
    }
}
