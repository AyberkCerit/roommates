package com.roommates.video;

import org.springframework.stereotype.Component;

import com.roommates.room.RoomContentRemover;

/** Silinen odanın video kuyruğu. */
@Component
public class VideoRoomContentRemover implements RoomContentRemover {
    private final VideoQueueItemRepository videoDeposu;

    public VideoRoomContentRemover(VideoQueueItemRepository videoDeposu) {
        this.videoDeposu = videoDeposu;
    }

    @Override
    public int order() {
        return 10;
    }

    @Override
    public void removeByRoomId(Long roomId) {
        videoDeposu.deleteByRoomId(roomId);
    }
}
