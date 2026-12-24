package com.roommates.room;

import java.util.List;
import java.util.Optional;

import com.roommates.common.web.PageQuery;

public interface RoomRepository {
    Room save(Room room);

    Optional<Room> findById(Long id);

    List<Room> findAll();

    Room update(Room room);

    void delete(Room room);

    /** Sahipleriyle birlikte tek sayfa; {@code orderBy} yalnız {@code SortParser} çıktısı olmalıdır. */
    List<Room> search(RoomSearch filter, PageQuery page, String orderBy);

    long count(RoomSearch filter);
}
