package com.roommates.room;

import java.util.List;
import java.util.Optional;

import com.roommates.common.web.PageQuery;

public interface RoomBanRepository {
    RoomBan save(RoomBan ban);

    Optional<RoomBan> findByRoomIdAndUserId(Long roomId, Long userId);

    /** Kullanıcılarıyla birlikte tek sayfa, en yeni engel önce. */
    List<RoomBan> findPageByRoomId(Long roomId, PageQuery page);

    long countByRoomId(Long roomId);

    void delete(RoomBan ban);

    int deleteByRoomId(Long roomId);
}
