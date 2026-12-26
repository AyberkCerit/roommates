package com.roommates.realtime;

/** Defterin bildirdiği durum değişimi; {@link RoomPresence} onu odaya yayınlar. */
record PresenceChange(Long roomId, Long userId, boolean online) {
}
