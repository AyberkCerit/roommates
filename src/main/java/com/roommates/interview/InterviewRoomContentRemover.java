package com.roommates.interview;

import org.springframework.stereotype.Component;

import com.roommates.room.RoomContentRemover;
import com.roommates.room.RoomRepository;

/**
 * Silinen odanın mülakat oturumları. Tamamlananlar geri bildirimleriyle geçmişte kalır (ODA-11), diğerleri
 * silinir; geri bildirim yalnız tamamlanmış oturumda olduğu için silinenlerin geri bildirimi yoktur.
 */
@Component
public class InterviewRoomContentRemover implements RoomContentRemover {
    private final InterviewSessionRepository mulakatDeposu;
    private final RoomRepository odaDeposu;

    public InterviewRoomContentRemover(InterviewSessionRepository mulakatDeposu, RoomRepository odaDeposu) {
        this.mulakatDeposu = mulakatDeposu;
        this.odaDeposu = odaDeposu;
    }

    @Override
    public int order() {
        return 30;
    }

    @Override
    public void removeByRoomId(Long roomId) {
        String odaAdi = odaDeposu.findById(roomId).orElseThrow().getName();
        mulakatDeposu.detachCompletedByRoomId(roomId, odaAdi);
        mulakatDeposu.deleteByRoomId(roomId);
    }
}
