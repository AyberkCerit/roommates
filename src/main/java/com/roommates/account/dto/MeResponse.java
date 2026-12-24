package com.roommates.account.dto;

import java.time.Instant;

import com.roommates.user.User;

public record MeResponse(
        Long id,
        String username,
        String email,
        String displayName,
        Instant createdAt
) {
    public static MeResponse from(User kullanici) {
        return new MeResponse(
                kullanici.getId(),
                kullanici.getUsername(),
                kullanici.getEmail(),
                kullanici.getDisplayName(),
                kullanici.getCreatedAt());
    }

    // Spring ayrıntılı günlükte cevap gövdesini yazar; e-posta orada görünmemeli.
    @Override
    public String toString() {
        return "MeResponse[id=" + id + ", username=" + username + ", email=***, displayName=" + displayName
                + ", createdAt=" + createdAt + "]";
    }
}
