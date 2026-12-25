package com.roommates.message;

import org.springframework.stereotype.Component;

import com.roommates.room.RoomContentRemover;

/** Silinen odanın mesajları. */
@Component
public class MessageRoomContentRemover implements RoomContentRemover {
    private final MessageRepository mesajDeposu;

    public MessageRoomContentRemover(MessageRepository mesajDeposu) {
        this.mesajDeposu = mesajDeposu;
    }

    @Override
    public int order() {
        return 40;
    }

    @Override
    public void removeByRoomId(Long roomId) {
        mesajDeposu.deleteByRoomId(roomId);
    }
}
