package com.roommates.room;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import com.roommates.common.web.PageQuery;

public interface RoomInviteRepository {
    RoomInvite save(RoomInvite invite);

    Optional<RoomInvite> findByRoomIdAndId(Long roomId, Long id);

    Optional<RoomInvite> findByRoomIdAndCode(Long roomId, String code);

    /** Tek sayfa, en yeni kod önce. */
    List<RoomInvite> findPageByRoomId(Long roomId, PageQuery page);

    long countByRoomId(Long roomId);

    /** Odanın {@code now} anında açık (iptal edilmemiş, süresi dolmamış) kodlarını iptal eder. */
    int revokeOpenByRoomId(Long roomId, Instant now);

    /** Kullanıcının ürettiği bütün kodları iptal eder. */
    int revokeByCreatorId(Long userId);

    /** Kullanıcının bu odada ürettiği bütün kodları iptal eder. */
    int revokeByRoomIdAndCreatorId(Long roomId, Long userId);

    int deleteByRoomId(Long roomId);

    /** Kullanıcının davet kodu ürettiği odalar. */
    List<Long> findRoomIdsByCreatorId(Long userId);
}
