package com.roommates.room;

/**
 * Bir modülün odaya bağlı içeriğini silen adım. {@link RoomDeletionService} bütün adımları odanın kilidi altında,
 * silmeyle aynı transaction'da, küçükten büyüğe sırayla çağırır. Odaya bağlı yeni tablo ekleyen modül bir adım
 * ekler; iki adım aynı sırayı alamaz.
 */
public interface RoomContentRemover {
    int order();

    void removeByRoomId(Long roomId);
}
