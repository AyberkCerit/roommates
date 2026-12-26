package com.roommates.common.event;

import com.fasterxml.jackson.annotation.JsonIgnore;

/**
 * {@code MEMBER_REMOVED}: bu kullanıcı artık üye değil; odanın olayları ona gitmemelidir. Neden uygulama içindir,
 * istemciye gönderilmez: çıkarılıp engellenmeyi ya da hesabın silindiğini REST de sıradan üyeye söylemez.
 */
public record MemberRemoved(Long userId, @JsonIgnore Reason reason) {
    public enum Reason {
        /** Kendisi ayrıldı. */
        LEFT,
        /** Sahip veya moderatör çıkarıp engelledi. */
        REMOVED,
        /** Hesabı silindi. */
        ACCOUNT_DELETED
    }
}
