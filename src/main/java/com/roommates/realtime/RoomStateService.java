package com.roommates.realtime;

import com.roommates.realtime.dto.RoomStateResponse;

public interface RoomStateService {
    /** Oda yoksa 404, üye değilse 403. */
    RoomStateResponse state(Long roomId, Long userId);
}
