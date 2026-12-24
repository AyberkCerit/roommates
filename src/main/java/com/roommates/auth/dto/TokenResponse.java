package com.roommates.auth.dto;

public record TokenResponse(
        String accessToken,
        String tokenType,
        long expiresInSeconds
) {
    // Spring ayrıntılı günlükte cevap gövdesini yazar; token orada görünmemeli.
    @Override
    public String toString() {
        return "TokenResponse[accessToken=***, tokenType=" + tokenType
                + ", expiresInSeconds=" + expiresInSeconds + "]";
    }
}
