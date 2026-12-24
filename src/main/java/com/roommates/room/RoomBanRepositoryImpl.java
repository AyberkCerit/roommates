package com.roommates.room;

import java.util.List;
import java.util.Optional;

import jakarta.persistence.EntityManager;

import org.springframework.stereotype.Repository;

import com.roommates.common.web.PageQuery;

@Repository
public class RoomBanRepositoryImpl implements RoomBanRepository {
    private final EntityManager entityManager;

    public RoomBanRepositoryImpl(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    public RoomBan save(RoomBan ban) {
        entityManager.persist(ban);
        return ban;
    }

    @Override
    public Optional<RoomBan> findByRoomIdAndUserId(Long roomId, Long userId) {
        List<RoomBan> bulunanlar = entityManager
                .createQuery("SELECT b FROM RoomBan b "
                        + "WHERE b.room.id = :roomId AND b.user.id = :userId", RoomBan.class)
                .setParameter("roomId", roomId)
                .setParameter("userId", userId)
                .getResultList();
        if (bulunanlar.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(bulunanlar.get(0));
    }

    @Override
    public List<RoomBan> findPageByRoomId(Long roomId, PageQuery page) {
        return entityManager
                .createQuery("SELECT b FROM RoomBan b JOIN FETCH b.user "
                        + "WHERE b.room.id = :roomId ORDER BY b.bannedAt DESC, b.id DESC", RoomBan.class)
                .setParameter("roomId", roomId)
                .setFirstResult(page.offset())
                .setMaxResults(page.size())
                .getResultList();
    }

    @Override
    public long countByRoomId(Long roomId) {
        return entityManager
                .createQuery("SELECT COUNT(b) FROM RoomBan b WHERE b.room.id = :roomId", Long.class)
                .setParameter("roomId", roomId)
                .getSingleResult();
    }

    @Override
    public void delete(RoomBan ban) {
        entityManager.remove(ban);
    }

    @Override
    public int deleteByRoomId(Long roomId) {
        return entityManager
                .createQuery("DELETE FROM RoomBan b WHERE b.room.id = :roomId")
                .setParameter("roomId", roomId)
                .executeUpdate();
    }
}
