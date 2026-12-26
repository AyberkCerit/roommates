package com.roommates.playback.dto;

import java.time.Instant;
import java.util.Optional;

import io.swagger.v3.oas.annotations.media.Schema;

import com.roommates.playback.PlaybackState;
import com.roommates.video.VideoQueueItem;

public record PlaybackResponse(
        @Schema(description = "Yüklü video; yoksa null") Long videoId,
        String youtubeVideoId,
        boolean playing,
        @Schema(description = "measuredAt anındaki konum. Oynuyorsa istemci serverTime - measuredAt (negatifse "
                + "0) ile kendi geçen süresini ekler.") double positionSeconds,
        @Schema(description = "Son değişikliğin sunucu zamanı; odada hiç video yüklenmediyse null. Her "
                + "değişiklikte ilerler: daha eski değerli olay atılır.") Instant measuredAt,
        @Schema(description = "Cevabın hazırlandığı an") Instant serverTime) {

    /** Video yoksa (hiç yüklenmedi ya da silindi) durum boştur. */
    public static PlaybackResponse from(PlaybackState durum, Instant serverTime) {
        VideoQueueItem video = durum.getVideo();
        if (video == null) {
            return new PlaybackResponse(null, null, false, 0, durum.getMeasuredAt(), serverTime);
        }
        return new PlaybackResponse(video.getId(), video.getYoutubeVideoId(), durum.isPlaying(),
                durum.getPositionSeconds(), durum.getMeasuredAt(), serverTime);
    }

    /** Odada henüz hiç video yüklenmediyse (satır yoksa) boş durum. */
    public static PlaybackResponse of(Optional<PlaybackState> durum, Instant serverTime) {
        return durum.map(bulunan -> from(bulunan, serverTime))
                .orElseGet(() -> new PlaybackResponse(null, null, false, 0, null, serverTime));
    }
}
