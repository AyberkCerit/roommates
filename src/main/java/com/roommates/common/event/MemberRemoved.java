package com.roommates.common.event;

/** {@code MEMBER_REMOVED}: bu kullanıcı artık üye değil; odanın olayları ona gitmemelidir. */
public record MemberRemoved(Long userId, Reason reason) {
    public enum Reason {
        /** Kendisi ayrıldı. */
        LEFT,
        /** Sahip veya moderatör çıkarıp engelledi. */
        REMOVED,
        /** Hesabı silindi. */
        ACCOUNT_DELETED
    }
}
