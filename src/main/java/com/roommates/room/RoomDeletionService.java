package com.roommates.room;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.roommates.common.error.ResourceNotFoundException;
import com.roommates.interview.InterviewSessionRepository;
import com.roommates.study.StudySessionRepository;
import com.roommates.video.VideoQueueItemRepository;

/**
 * Odayı ona bağlı her şeyle birlikte siler; yetki denetlemez. Odaya bağlı yeni bir tablo ekleyen
 * modülün silme adımı da buraya, odanın silinmesinden önceye eklenir.
 */
@Service
public class RoomDeletionService {
    private final RoomRepository odaDeposu;
    private final RoomMembershipRepository uyelikDeposu;
    private final RoomBanRepository engelDeposu;
    private final VideoQueueItemRepository videoDeposu;
    private final StudySessionRepository calismaDeposu;
    private final InterviewSessionRepository mulakatDeposu;

    public RoomDeletionService(RoomRepository odaDeposu,
                               RoomMembershipRepository uyelikDeposu,
                               RoomBanRepository engelDeposu,
                               VideoQueueItemRepository videoDeposu,
                               StudySessionRepository calismaDeposu,
                               InterviewSessionRepository mulakatDeposu) {
        this.odaDeposu = odaDeposu;
        this.uyelikDeposu = uyelikDeposu;
        this.engelDeposu = engelDeposu;
        this.videoDeposu = videoDeposu;
        this.calismaDeposu = calismaDeposu;
        this.mulakatDeposu = mulakatDeposu;
    }

    @Transactional
    public void delete(Long roomId) {
        Room oda = odaDeposu.findByIdForUpdate(roomId)
                .orElseThrow(() -> new ResourceNotFoundException("Oda", roomId));

        videoDeposu.deleteByRoomId(roomId);
        calismaDeposu.deleteByRoomId(roomId);
        mulakatDeposu.deleteByRoomId(roomId);
        uyelikDeposu.deleteByRoomId(roomId);
        engelDeposu.deleteByRoomId(roomId);
        odaDeposu.delete(oda);
    }
}
