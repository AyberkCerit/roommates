package com.roommates.common.event;

/** {@code PARTICIPANTS_CHANGED}: bu kullanıcı oturuma katıldı ya da ayrıldı; katılımcı listesi yeniden okunur. */
public record ParticipantsChanged(Long sessionId, Long userId) {
}
