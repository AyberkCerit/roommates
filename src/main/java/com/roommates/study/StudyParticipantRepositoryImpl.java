package com.roommates.study;

import java.util.List;
import java.util.Optional;

import jakarta.persistence.EntityManager;

import org.springframework.stereotype.Repository;

@Repository
public class StudyParticipantRepositoryImpl implements StudyParticipantRepository {
    private final EntityManager entityManager;

    public StudyParticipantRepositoryImpl(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    public StudyParticipant save(StudyParticipant participant) {
        entityManager.persist(participant);
        return participant;
    }

    @Override
    public Optional<Long> findActiveRoomId(Long userId) {
        return entityManager
                .createQuery("SELECT p.session.room.id FROM StudyParticipant p "
                        + "WHERE p.user.id = :userId AND p.leftAt IS NULL", Long.class)
                .setParameter("userId", userId)
                .getResultList().stream()
                .findFirst();
    }

    @Override
    public Optional<StudyParticipant> findActiveByUserId(Long userId) {
        return entityManager
                .createQuery("SELECT p FROM StudyParticipant p JOIN FETCH p.session "
                        + "WHERE p.user.id = :userId AND p.leftAt IS NULL", StudyParticipant.class)
                .setParameter("userId", userId)
                .getResultList().stream()
                .findFirst();
    }

    @Override
    public List<StudyParticipant> findOpenBySessionId(Long sessionId) {
        return entityManager
                .createQuery("SELECT p FROM StudyParticipant p "
                        + "WHERE p.session.id = :sessionId AND p.leftAt IS NULL", StudyParticipant.class)
                .setParameter("sessionId", sessionId)
                .getResultList();
    }

    @Override
    public List<StudyParticipant> findBySessionId(Long sessionId) {
        return entityManager
                .createQuery("SELECT p FROM StudyParticipant p JOIN FETCH p.user "
                        + "WHERE p.session.id = :sessionId ORDER BY p.id", StudyParticipant.class)
                .setParameter("sessionId", sessionId)
                .getResultList();
    }

    @Override
    public List<StudyParticipant> findByRoomId(Long roomId) {
        return entityManager
                .createQuery("SELECT p FROM StudyParticipant p JOIN FETCH p.session s "
                        + "WHERE s.room.id = :roomId ORDER BY p.id", StudyParticipant.class)
                .setParameter("roomId", roomId)
                .getResultList();
    }

    @Override
    public List<StudyParticipant> findHistoryByUserId(Long userId) {
        return entityManager
                .createQuery("SELECT p FROM StudyParticipant p LEFT JOIN FETCH p.session s "
                        + "LEFT JOIN FETCH s.room WHERE p.user.id = :userId ORDER BY p.id", StudyParticipant.class)
                .setParameter("userId", userId)
                .getResultList();
    }

    @Override
    public List<Long> findRoomIdsByUserId(Long userId) {
        return entityManager
                .createQuery("SELECT DISTINCT p.session.room.id FROM StudyParticipant p WHERE p.user.id = :userId",
                        Long.class)
                .setParameter("userId", userId)
                .getResultList();
    }

    @Override
    public void flush() {
        entityManager.flush();
    }
}
