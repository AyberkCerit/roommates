package com.roommates.common.event;

/** {@code MEMBERS_CHANGED}: bu kullanıcı katıldı ya da rolü değişti; üye listesi yeniden okunur. */
public record MembersChanged(Long userId) {
}
