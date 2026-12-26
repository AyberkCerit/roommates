package com.roommates.playback;

import com.roommates.playback.dto.PlaybackCommand;
import com.roommates.playback.dto.PlaybackResponse;

public interface PlaybackService {
    /** Oda yoksa 404, üye değilse 403, izleme odası değilse 400. */
    PlaybackResponse state(Long roomId, Long userId);

    /** Yalnız moderatör ve sahip (ZMN-03). Durum değişirse {@code PLAYBACK_CHANGED} yayınlanır. */
    void execute(Long roomId, PlaybackCommand command, Long userId);
}
