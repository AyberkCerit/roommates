package com.roommates.room;

import java.util.Set;

/** Odada kimin çevrimiçi olduğu (ZMN-07). Bağlantıları tutan {@code realtime} paketi uygular. */
public interface OnlineMembers {
    Set<Long> onlineUserIds(Long roomId);
}
