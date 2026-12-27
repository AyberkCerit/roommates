package com.roommates.room;

import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import com.roommates.common.event.RoomEvent;
import com.roommates.common.event.RoomEventType;

/**
 * Odayı ona bağlı her şeyle birlikte siler; yetki denetlemez. Başka modüllerin içeriğini onların
 * {@link RoomContentRemover} adımları siler; bu paketin kendi tabloları onlardan sonra gelir.
 */
@Component
public class RoomDeletionService {
    private final RoomAccess odaErisimi;
    private final RoomRepository odaDeposu;
    private final RoomMembershipRepository uyelikDeposu;
    private final RoomBanRepository engelDeposu;
    private final RoomInviteRepository davetDeposu;
    private final List<RoomContentRemover> icerikSiliciler;
    private final ApplicationEventPublisher olayYayinci;
    private final Clock saat;

    public RoomDeletionService(RoomAccess odaErisimi,
                               RoomRepository odaDeposu,
                               RoomMembershipRepository uyelikDeposu,
                               RoomBanRepository engelDeposu,
                               RoomInviteRepository davetDeposu,
                               List<RoomContentRemover> icerikSiliciler,
                               ApplicationEventPublisher olayYayinci,
                               Clock saat) {
        this.odaErisimi = odaErisimi;
        this.odaDeposu = odaDeposu;
        this.uyelikDeposu = uyelikDeposu;
        this.engelDeposu = engelDeposu;
        this.davetDeposu = davetDeposu;
        this.icerikSiliciler = icerikSiliciler.stream()
                .sorted(Comparator.comparingInt(RoomContentRemover::order))
                .toList();
        this.olayYayinci = olayYayinci;
        this.saat = saat;
    }

    /**
     * Oda kilitlendikten sonra hâlâ {@code before} anından beri etkinlik görmemişse siler.
     *
     * @return oda silindiyse {@code true}; bu arada silinmiş veya etkinlik görmüşse {@code false}
     */
    @Transactional
    public boolean deleteIfInactive(Long roomId, Instant before) {
        boolean etkinliksiz = odaDeposu.findByIdForUpdate(roomId)
                .filter(oda -> oda.getLastActivityAt().isBefore(before))
                .isPresent();
        if (etkinliksiz) {
            delete(roomId);
        }
        return etkinliksiz;
    }

    @Transactional
    public void delete(Long roomId) {
        Room oda = odaErisimi.lockRoom(roomId);

        for (RoomContentRemover silici : icerikSiliciler) {
            silici.removeByRoomId(roomId);
        }
        // Kullanıcı silme de engel ve davet satırlarını üyelikten önce kilitler; ters sıra deadlock üretir.
        engelDeposu.deleteByRoomId(roomId);
        davetDeposu.deleteByRoomId(roomId);
        uyelikDeposu.deleteByRoomId(roomId);
        odaDeposu.delete(oda);

        olayYayinci.publishEvent(new RoomEvent(RoomEventType.ROOM_DELETED, roomId, Instant.now(saat), null));
    }
}
