package com.roommates.interview;

import org.springframework.stereotype.Component;

import com.roommates.room.RoomContentRemover;

/** Silinen odanın mülakat oturumları ve geri bildirimleri. */
@Component
public class InterviewRoomContentRemover implements RoomContentRemover {
    private final InterviewSessionRepository mulakatDeposu;

    private final FeedbackRepository geriBildirimDeposu;

    public InterviewRoomContentRemover(InterviewSessionRepository mulakatDeposu,
                                       FeedbackRepository geriBildirimDeposu) {
        this.mulakatDeposu = mulakatDeposu;
        this.geriBildirimDeposu = geriBildirimDeposu;
    }

    @Override
    public int order() {
        return 30;
    }

    @Override
    public void removeByRoomId(Long roomId) {
        geriBildirimDeposu.deleteByRoomId(roomId);
        mulakatDeposu.deleteByRoomId(roomId);
    }
}
