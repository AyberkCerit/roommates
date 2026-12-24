package com.roommates.room.dto;

/** Gövde isteğe bağlıdır; kod yalnız özel odalar içindir. */
public record JoinRequest(String inviteCode) {
    @Override
    public String toString() {
        return "JoinRequest[inviteCode=***]";
    }
}
