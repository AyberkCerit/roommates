package com.roommates.room;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.TypedQuery;

import org.springframework.stereotype.Repository;

import com.roommates.common.web.PageQuery;

@Repository
public class RoomRepositoryImpl implements RoomRepository {
    private static final String ARAMA_KOSULU = "WHERE (:type IS NULL OR r.type = :type) "
            + "AND (:visibility IS NULL OR r.visibility = :visibility) "
            + "AND (:adDeseni IS NULL OR LOWER(r.name) LIKE LOWER(:adDeseni) ESCAPE '!') "
            + "AND (r.visibility = com.roommates.room.RoomVisibility.PUBLIC OR EXISTS ("
            + "SELECT m.id FROM RoomMembership m WHERE m.room = r AND m.user.id = :viewerId)) ";

    private final EntityManager entityManager;

    public RoomRepositoryImpl(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    public Room save(Room room) {
        entityManager.persist(room);
        return room;
    }

    @Override
    public Optional<Room> findById(Long id) {
        Room oda = entityManager.find(Room.class, id);
        return Optional.ofNullable(oda);
    }

    @Override
    public Optional<Room> findByIdForUpdate(Long id) {
        Room oda = entityManager.find(Room.class, id, LockModeType.PESSIMISTIC_WRITE);
        return Optional.ofNullable(oda);
    }

    @Override
    public List<Room> findAll() {
        return entityManager
                .createQuery("SELECT r FROM Room r ORDER BY r.id", Room.class)
                .getResultList();
    }

    @Override
    public List<Long> findIdsInactiveSince(Instant before) {
        return entityManager
                .createQuery("SELECT r.id FROM Room r WHERE r.lastActivityAt < :before ORDER BY r.id", Long.class)
                .setParameter("before", before)
                .getResultList();
    }

    @Override
    public List<Long> findIdsByOwnerId(Long ownerId) {
        return entityManager
                .createQuery("SELECT r.id FROM Room r WHERE r.owner.id = :ownerId ORDER BY r.id", Long.class)
                .setParameter("ownerId", ownerId)
                .getResultList();
    }

    @Override
    public Room update(Room room) {
        return entityManager.merge(room);
    }

    @Override
    public void delete(Room room) {
        entityManager.remove(room);
    }

    @Override
    public List<Room> search(RoomSearch filter, PageQuery page, String orderBy) {
        TypedQuery<Room> sorgu = entityManager.createQuery(
                "SELECT r FROM Room r JOIN FETCH r.owner " + ARAMA_KOSULU + "ORDER BY " + orderBy, Room.class);
        return aramaDegerleriniBagla(sorgu, filter)
                .setFirstResult(page.offset())
                .setMaxResults(page.size())
                .getResultList();
    }

    @Override
    public long count(RoomSearch filter) {
        TypedQuery<Long> sorgu = entityManager.createQuery(
                "SELECT COUNT(r) FROM Room r " + ARAMA_KOSULU, Long.class);
        return aramaDegerleriniBagla(sorgu, filter).getSingleResult();
    }

    private <T> TypedQuery<T> aramaDegerleriniBagla(TypedQuery<T> sorgu, RoomSearch filtre) {
        return sorgu
                .setParameter("type", filtre.type())
                .setParameter("visibility", filtre.visibility())
                .setParameter("adDeseni", iceriyorDeseni(filtre.nameContains()))
                .setParameter("viewerId", filtre.viewerId());
    }

    // Aranan metindeki %, _ ve kaçış karakteri (!) joker değil, sıradan karakterdir.
    private String iceriyorDeseni(String aranan) {
        if (aranan == null || aranan.isEmpty()) {
            return null;
        }
        String kacisli = aranan.replace("!", "!!").replace("%", "!%").replace("_", "!_");
        return "%" + kacisli + "%";
    }
}
