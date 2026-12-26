package com.roommates.playback;

import org.springframework.stereotype.Component;

import com.roommates.room.RoomContentRemover;

/** Silinen odanın oynatma durumu. */
@Component
public class PlaybackRoomContentRemover implements RoomContentRemover {
    private final PlaybackRepository durumDeposu;

    public PlaybackRoomContentRemover(PlaybackRepository durumDeposu) {
        this.durumDeposu = durumDeposu;
    }

    @Override
    public int order() {
        return 5;
    }

    @Override
    public void removeByRoomId(Long roomId) {
        durumDeposu.deleteByRoomId(roomId);
    }
}
