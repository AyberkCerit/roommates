package com.roommates.room;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;

public interface RoomMembershipRepository {
    RoomMembership save(RoomMembership membership);

    Optional<RoomMembership> findByRoomIdAndUserId(Long roomId, Long userId);

    long countByRoomId(Long roomId);

    /** Oda id'si → üye sayısı; üyesi olmayan oda sonuçta yer almaz. */
    Map<Long, Long> countByRoomIds(Collection<Long> roomIds);

    /** Oda id'si → kullanıcının rolü; üyesi olmadığı oda sonuçta yer almaz. */
    Map<Long, RoomRole> findRolesByUserId(Long userId, Collection<Long> roomIds);

    int deleteByRoomId(Long roomId);
}
