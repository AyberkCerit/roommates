package com.roommates.interview;

import org.springframework.stereotype.Component;

import com.roommates.room.RoomContentRemover;
import com.roommates.room.RoomRepository;

/**
 * Silinen odanın mülakat oturumları. Kişisi kalan tamamlanmış oturumlar geri bildirimleriyle geçmişte kalır
 * (ODA-11), diğerleri silinir; geri bildirimleri veritabanında birlikte gider.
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
        // İki kişisinin de hesabı silinmiş oturuma geçmişten kimse ulaşamaz.
        mulakatDeposu.deleteWithoutPeopleByRoomId(roomId);
        mulakatDeposu.detachCompletedByRoomId(roomId, odaAdi);
        mulakatDeposu.deleteByRoomId(roomId);
    }
}
