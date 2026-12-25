package com.roommates.study;

import org.springframework.stereotype.Component;

import com.roommates.room.RoomContentRemover;

/** Silinen odanın çalışma oturumları. */
@Component
public class StudyRoomContentRemover implements RoomContentRemover {
    private final StudySessionRepository oturumDeposu;

    public StudyRoomContentRemover(StudySessionRepository oturumDeposu) {
        this.oturumDeposu = oturumDeposu;
    }

    @Override
    public int order() {
        return 20;
    }

    @Override
    public void removeByRoomId(Long roomId) {
        oturumDeposu.deleteByRoomId(roomId);
    }
}
