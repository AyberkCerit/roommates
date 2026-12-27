package com.roommates.room;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import jakarta.persistence.EntityManager;

import org.springframework.stereotype.Repository;

import com.roommates.common.web.PageQuery;

@Repository
public class RoomInviteRepositoryImpl implements RoomInviteRepository {
    private final EntityManager entityManager;

    public RoomInviteRepositoryImpl(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    public RoomInvite save(RoomInvite invite) {
        entityManager.persist(invite);
        return invite;
    }

    @Override
    public Optional<RoomInvite> findByRoomIdAndId(Long roomId, Long id) {
        return entityManager
                .createQuery("SELECT i FROM RoomInvite i "
                        + "WHERE i.room.id = :roomId AND i.id = :id", RoomInvite.class)
                .setParameter("roomId", roomId)
                .setParameter("id", id)
                .getResultStream()
                .findFirst();
    }

    @Override
    public Optional<RoomInvite> findByRoomIdAndCode(Long roomId, String code) {
        return entityManager
                .createQuery("SELECT i FROM RoomInvite i "
                        + "WHERE i.room.id = :roomId AND i.code = :code", RoomInvite.class)
                .setParameter("roomId", roomId)
                .setParameter("code", code)
                .getResultStream()
                .findFirst();
    }

    @Override
    public List<RoomInvite> findPageByRoomId(Long roomId, PageQuery page) {
        return entityManager
                .createQuery("SELECT i FROM RoomInvite i WHERE i.room.id = :roomId "
                        + "ORDER BY i.createdAt DESC, i.id DESC", RoomInvite.class)
                .setParameter("roomId", roomId)
                .setFirstResult(page.offset())
                .setMaxResults(page.size())
                .getResultList();
    }

    @Override
    public long countByRoomId(Long roomId) {
        return entityManager
                .createQuery("SELECT COUNT(i) FROM RoomInvite i WHERE i.room.id = :roomId", Long.class)
                .setParameter("roomId", roomId)
                .getSingleResult();
    }

    @Override
    public int revokeOpenByRoomId(Long roomId, Instant now) {
        return entityManager
                .createQuery("UPDATE RoomInvite i SET i.revoked = true WHERE i.room.id = :roomId "
                        + "AND i.revoked = false AND (i.expiresAt IS NULL OR i.expiresAt > :now)")
                .setParameter("roomId", roomId)
                .setParameter("now", now)
                .executeUpdate();
    }

    @Override
    public int revokeByCreatorId(Long userId) {
        return entityManager
                .createQuery("UPDATE RoomInvite i SET i.revoked = true "
                        + "WHERE i.createdBy.id = :userId AND i.revoked = false")
                .setParameter("userId", userId)
                .executeUpdate();
    }

    @Override
    public int revokeByRoomIdAndCreatorId(Long roomId, Long userId) {
        return entityManager
                .createQuery("UPDATE RoomInvite i SET i.revoked = true "
                        + "WHERE i.room.id = :roomId AND i.createdBy.id = :userId AND i.revoked = false")
                .setParameter("roomId", roomId)
                .setParameter("userId", userId)
                .executeUpdate();
    }

    @Override
    public int deleteByRoomId(Long roomId) {
        return entityManager
                .createQuery("DELETE FROM RoomInvite i WHERE i.room.id = :roomId")
                .setParameter("roomId", roomId)
                .executeUpdate();
    }

    @Override
    public List<Long> findRoomIdsByCreatorId(Long userId) {
        return entityManager
                .createQuery("SELECT DISTINCT e.room.id FROM RoomInvite e WHERE e.createdBy.id = :userId", Long.class)
                .setParameter("userId", userId)
                .getResultList();
    }
}
