package com.roommates.playback;

import java.util.Optional;

public interface PlaybackRepository {
    /** Video ile birlikte. */
    Optional<PlaybackState> findByRoomId(Long roomId);

    void save(PlaybackState state);

    int deleteByRoomId(Long roomId);
}
