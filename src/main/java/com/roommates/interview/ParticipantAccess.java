package com.roommates.interview;

import org.springframework.stereotype.Component;

import com.roommates.common.error.ForbiddenOperationException;
import com.roommates.common.error.ResourceNotFoundException;
import com.roommates.room.RoomAccess;

/** Bir oturumu yalnız odanın üyesi olan iki katılımcısına açar. Çağıranın transaction'ında çalışır. */
@Component
class ParticipantAccess {
    private final InterviewSessionRepository mulakatDeposu;
    private final RoomAccess odaErisimi;

    ParticipantAccess(InterviewSessionRepository mulakatDeposu, RoomAccess odaErisimi) {
        this.mulakatDeposu = mulakatDeposu;
        this.odaErisimi = odaErisimi;
    }

    /** Oturum yoksa 404; üye olmayan veya katılımcı olmayan 403 alır. */
    InterviewSession require(Long sessionId, Long userId) {
        InterviewSession mulakat = mulakatDeposu.findById(sessionId)
                .orElseThrow(() -> new ResourceNotFoundException("Mülakat oturumu", sessionId));
        odaErisimi.requireMember(mulakat.getRoom().getId(), userId);
        if (!mulakat.isParticipant(userId)) {
            throw new ForbiddenOperationException("Bu işlemi yalnız oturumun mülakatçısı veya adayı yapabilir");
        }
        return mulakat;
    }

    /**
     * Yazan işlemler için: önce odayı kilitler. Odası yalnız oturumdan öğrenildiği için
     * {@link RoomAccess#lockRoom}'daki istisnaya uyar: çağıran metot READ_COMMITTED ile çalışır ve bundan önce
     * hiçbir şey okumaz.
     */
    InterviewSession lockAndRequire(Long sessionId, Long userId) {
        Long roomId = mulakatDeposu.findRoomId(sessionId)
                .orElseThrow(() -> new ResourceNotFoundException("Mülakat oturumu", sessionId));
        odaErisimi.lockRoom(roomId);
        return require(sessionId, userId);
    }
}
