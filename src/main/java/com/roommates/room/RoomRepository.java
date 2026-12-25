package com.roommates.room;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import com.roommates.common.web.PageQuery;

public interface RoomRepository {
    Room save(Room room);

    Optional<Room> findById(Long id);

    /**
     * Yalnız oda satırını transaction sonuna kadar kilitler. Transaction'ın ilk veritabanı erişimi olmalıdır:
     * MySQL ilk okumada anlık görüntü alır, kilitten önce okuyan kod sonra eski satırları görür.
     */
    Optional<Room> findByIdForUpdate(Long id);

    List<Room> findAll();

    /** Son etkinliği {@code before} anından eski odaların numaraları, artan sırada. */
    List<Long> findIdsInactiveSince(Instant before);

    /** Kullanıcının sahip olduğu odaların numaraları, artan sırada. */
    List<Long> findIdsByOwnerId(Long ownerId);

    Room update(Room room);

    void delete(Room room);

    /** Sahipleriyle birlikte tek sayfa; {@code orderBy} yalnız {@code SortParser} çıktısı olmalıdır. */
    List<Room> search(RoomSearch filter, PageQuery page, String orderBy);

    long count(RoomSearch filter);
}
