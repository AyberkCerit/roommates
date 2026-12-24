package com.roommates.room.dto;

import java.time.Instant;

import com.roommates.room.Room;
import com.roommates.room.RoomRole;
import com.roommates.room.RoomType;
import com.roommates.room.RoomVisibility;

/** {@code myRole}, isteği yapanın odadaki rolüdür; üye değilse {@code null}. */
public record RoomResponse(
        Long id,
        String name,
        String description,
        RoomType type,
        RoomVisibility visibility,
        Integer maxMembers,
        Instant createdAt,
        Instant lastActivityAt,
        Long ownerId,
        String ownerUsername,
        long memberCount,
        RoomRole myRole
) {
    public static RoomResponse from(Room oda, long uyeSayisi, RoomRole rolum) {
        return new RoomResponse(
                oda.getId(),
                oda.getName(),
                oda.getDescription(),
                oda.getType(),
                oda.getVisibility(),
                oda.getMaxMembers(),
                oda.getCreatedAt(),
                oda.getLastActivityAt(),
                oda.getOwner().getId(),
                oda.getOwner().getUsername(),
                uyeSayisi,
                rolum);
    }
}
