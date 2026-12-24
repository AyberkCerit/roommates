package com.roommates.room.dto;

import java.time.Instant;

import com.roommates.room.RoomBan;

public record BanResponse(
        Long userId,
        String username,
        Instant bannedAt
) {
    public static BanResponse from(RoomBan engel) {
        return new BanResponse(
                engel.getUser().getId(),
                engel.getUser().getUsername(),
                engel.getBannedAt());
    }
}
