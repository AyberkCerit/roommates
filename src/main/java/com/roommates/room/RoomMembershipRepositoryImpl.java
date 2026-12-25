package com.roommates.room;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import jakarta.persistence.EntityManager;

import org.springframework.stereotype.Repository;

import com.roommates.common.web.PageQuery;

@Repository
public class RoomMembershipRepositoryImpl implements RoomMembershipRepository {
    private final EntityManager entityManager;

    public RoomMembershipRepositoryImpl(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    public RoomMembership save(RoomMembership membership) {
        entityManager.persist(membership);
        return membership;
    }

    @Override
    public Optional<RoomMembership> findByRoomIdAndUserId(Long roomId, Long userId) {
        List<RoomMembership> bulunanlar = entityManager
                .createQuery("SELECT m FROM RoomMembership m "
                        + "WHERE m.room.id = :roomId AND m.user.id = :userId", RoomMembership.class)
                .setParameter("roomId", roomId)
                .setParameter("userId", userId)
                .getResultList();
        if (bulunanlar.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(bulunanlar.get(0));
    }

    @Override
    public List<RoomMembership> findPageByRoomId(Long roomId, PageQuery page, String orderBy) {
        return entityManager
                .createQuery("SELECT m FROM RoomMembership m JOIN FETCH m.user u "
                        + "WHERE m.room.id = :roomId ORDER BY " + orderBy, RoomMembership.class)
                .setParameter("roomId", roomId)
                .setFirstResult(page.offset())
                .setMaxResults(page.size())
                .getResultList();
    }

    @Override
    public long countByRoomId(Long roomId) {
        return entityManager
                .createQuery("SELECT COUNT(m) FROM RoomMembership m WHERE m.room.id = :roomId", Long.class)
                .setParameter("roomId", roomId)
                .getSingleResult();
    }

    @Override
    public Map<Long, Long> countByRoomIds(Collection<Long> roomIds) {
        List<Object[]> satirlar = entityManager
                .createQuery("SELECT m.room.id, COUNT(m) FROM RoomMembership m "
                        + "WHERE m.room.id IN :roomIds GROUP BY m.room.id", Object[].class)
                .setParameter("roomIds", roomIds)
                .getResultList();

        Map<Long, Long> sayilar = new HashMap<>();
        for (Object[] satir : satirlar) {
            sayilar.put((Long) satir[0], (Long) satir[1]);
        }
        return sayilar;
    }

    @Override
    public Map<Long, RoomRole> findRolesByUserId(Long userId, Collection<Long> roomIds) {
        List<Object[]> satirlar = entityManager
                .createQuery("SELECT m.room.id, m.role FROM RoomMembership m "
                        + "WHERE m.user.id = :userId AND m.room.id IN :roomIds", Object[].class)
                .setParameter("userId", userId)
                .setParameter("roomIds", roomIds)
                .getResultList();

        Map<Long, RoomRole> roller = new HashMap<>();
        for (Object[] satir : satirlar) {
            roller.put((Long) satir[0], (RoomRole) satir[1]);
        }
        return roller;
    }

    @Override
    public List<Long> findRoomIdsByUserId(Long userId) {
        return entityManager
                .createQuery("SELECT m.room.id FROM RoomMembership m WHERE m.user.id = :userId "
                        + "ORDER BY m.room.id", Long.class)
                .setParameter("userId", userId)
                .getResultList();
    }

    @Override
    public void delete(RoomMembership membership) {
        entityManager.remove(membership);
    }

    @Override
    public int deleteByRoomId(Long roomId) {
        return entityManager
                .createQuery("DELETE FROM RoomMembership m WHERE m.room.id = :roomId")
                .setParameter("roomId", roomId)
                .executeUpdate();
    }
}
