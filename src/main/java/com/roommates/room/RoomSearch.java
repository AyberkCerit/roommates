package com.roommates.room;

/**
 * Oda listesinin filtreleri; {@code viewerId} dışında {@code null} olan alan filtrelemez.
 *
 * @param viewerId listeyi isteyen kullanıcı; açık odaları ve yalnız üyesi olduğu özel odaları görür
 */
public record RoomSearch(RoomType type, RoomVisibility visibility, String nameContains, Long viewerId) {
}
