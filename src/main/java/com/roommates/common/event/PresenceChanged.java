package com.roommates.common.event;

/** {@code PRESENCE_CHANGED}: bu kullanıcı odada çevrimiçi oldu ya da artık değil. */
public record PresenceChanged(Long userId, boolean online) {
}
