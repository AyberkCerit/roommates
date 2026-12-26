package com.roommates.playback;

import java.util.Optional;

import jakarta.persistence.EntityManager;

import org.springframework.stereotype.Repository;

@Repository
public class PlaybackRepositoryImpl implements PlaybackRepository {
    private final EntityManager entityManager;

    public PlaybackRepositoryImpl(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    public Optional<PlaybackState> findByRoomId(Long roomId) {
        return entityManager
                .createQuery("SELECT p FROM PlaybackState p LEFT JOIN FETCH p.video WHERE p.roomId = :roomId",
                        PlaybackState.class)
                .setParameter("roomId", roomId)
                .getResultStream()
                .findFirst();
    }

    @Override
    public void save(PlaybackState state) {
        entityManager.persist(state);
    }

    @Override
    public int deleteByRoomId(Long roomId) {
        return entityManager
                .createQuery("DELETE FROM PlaybackState p WHERE p.roomId = :roomId")
                .setParameter("roomId", roomId)
                .executeUpdate();
    }
}
