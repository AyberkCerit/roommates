package com.roommates.interview;

import org.springframework.stereotype.Component;

import com.roommates.room.RoomContentRemover;

/** Silinen odanın mülakat oturumları. */
@Component
public class InterviewRoomContentRemover implements RoomContentRemover {
    private final InterviewSessionRepository mulakatDeposu;

    public InterviewRoomContentRemover(InterviewSessionRepository mulakatDeposu) {
        this.mulakatDeposu = mulakatDeposu;
    }

    @Override
    public int order() {
        return 30;
    }

    @Override
    public void removeByRoomId(Long roomId) {
        mulakatDeposu.deleteByRoomId(roomId);
    }
}
