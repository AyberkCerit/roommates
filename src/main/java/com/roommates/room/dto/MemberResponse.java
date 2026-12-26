package com.roommates.room.dto;

import java.time.Instant;

import com.roommates.room.RoomMembership;
import com.roommates.room.RoomRole;

public record MemberResponse(
        Long userId,
        String username,
        String displayName,
        RoomRole role,
        Instant joinedAt,
        boolean online
) {
    public static MemberResponse from(RoomMembership uyelik, boolean online) {
        return new MemberResponse(
                uyelik.getUser().getId(),
                uyelik.getUser().getUsername(),
                uyelik.getUser().getDisplayName(),
                uyelik.getRole(),
                uyelik.getJoinedAt(),
                online);
    }
}
