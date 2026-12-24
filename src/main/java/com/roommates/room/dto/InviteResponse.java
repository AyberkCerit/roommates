package com.roommates.room.dto;

import java.time.Instant;

import com.roommates.room.RoomInvite;

public record InviteResponse(
        Long id,
        String code,
        Instant expiresAt,
        boolean revoked,
        Instant createdAt
) {
    public static InviteResponse from(RoomInvite davet) {
        return new InviteResponse(
                davet.getId(),
                davet.getCode(),
                davet.getExpiresAt(),
                davet.isRevoked(),
                davet.getCreatedAt());
    }

    // Spring ayrıntılı düzeylerde cevap gövdelerini toString ile yazar.
    @Override
    public String toString() {
        return "InviteResponse[id=" + id + ", code=***, expiresAt=" + expiresAt + ", revoked=" + revoked
                + ", createdAt=" + createdAt + "]";
    }
}
