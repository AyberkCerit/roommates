package com.roommates.room;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.roommates.interview.InterviewSessionRepository;
import com.roommates.study.StudySessionRepository;
import com.roommates.video.VideoQueueItemRepository;

/**
 * Odayı ona bağlı her şeyle birlikte siler; yetki denetlemez. Odaya bağlı yeni bir tablo ekleyen
 * modülün silme adımı da buraya, odanın silinmesinden önceye eklenir.
 */
@Service
public class RoomDeletionService {
    private final RoomAccess odaErisimi;
    private final RoomRepository odaDeposu;
    private final RoomMembershipRepository uyelikDeposu;
    private final RoomBanRepository engelDeposu;
    private final RoomInviteRepository davetDeposu;
    private final VideoQueueItemRepository videoDeposu;
    private final StudySessionRepository calismaDeposu;
    private final InterviewSessionRepository mulakatDeposu;

    public RoomDeletionService(RoomAccess odaErisimi,
                               RoomRepository odaDeposu,
                               RoomMembershipRepository uyelikDeposu,
                               RoomBanRepository engelDeposu,
                               RoomInviteRepository davetDeposu,
                               VideoQueueItemRepository videoDeposu,
                               StudySessionRepository calismaDeposu,
                               InterviewSessionRepository mulakatDeposu) {
        this.odaErisimi = odaErisimi;
        this.odaDeposu = odaDeposu;
        this.uyelikDeposu = uyelikDeposu;
        this.engelDeposu = engelDeposu;
        this.davetDeposu = davetDeposu;
        this.videoDeposu = videoDeposu;
        this.calismaDeposu = calismaDeposu;
        this.mulakatDeposu = mulakatDeposu;
    }

    @Transactional
    public void delete(Long roomId) {
        Room oda = odaErisimi.lockRoom(roomId);

        videoDeposu.deleteByRoomId(roomId);
        calismaDeposu.deleteByRoomId(roomId);
        mulakatDeposu.deleteByRoomId(roomId);
        // Kullanıcı silme de engel ve davet satırlarını üyelikten önce kilitler; ters sıra deadlock üretir.
        engelDeposu.deleteByRoomId(roomId);
        davetDeposu.deleteByRoomId(roomId);
        uyelikDeposu.deleteByRoomId(roomId);
        odaDeposu.delete(oda);
    }
}
