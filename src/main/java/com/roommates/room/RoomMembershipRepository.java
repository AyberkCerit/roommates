package com.roommates.room;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.roommates.common.web.PageQuery;

public interface RoomMembershipRepository {
    RoomMembership save(RoomMembership membership);

    Optional<RoomMembership> findByRoomIdAndUserId(Long roomId, Long userId);

    /** Kullanıcılarıyla birlikte tek sayfa; {@code orderBy} yalnız {@code SortParser} çıktısı olmalıdır. */
    List<RoomMembership> findPageByRoomId(Long roomId, PageQuery page, String orderBy);

    long countByRoomId(Long roomId);

    /** Oda id'si → üye sayısı; üyesi olmayan oda sonuçta yer almaz. */
    Map<Long, Long> countByRoomIds(Collection<Long> roomIds);

    /** Oda id'si → kullanıcının rolü; üyesi olmadığı oda sonuçta yer almaz. */
    Map<Long, RoomRole> findRolesByUserId(Long userId, Collection<Long> roomIds);

    void delete(RoomMembership membership);

    /** Kullanıcının üye olduğu odaların numaraları, artan sırada. */
    List<Long> findRoomIdsByUserId(Long userId);

    int deleteByRoomId(Long roomId);
}
