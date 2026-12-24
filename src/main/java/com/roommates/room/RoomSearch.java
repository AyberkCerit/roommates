package com.roommates.room;

/** Oda listesinin filtreleri; {@code null} olan alan filtrelemez. */
public record RoomSearch(RoomType type, RoomVisibility visibility, String nameContains) {
}
