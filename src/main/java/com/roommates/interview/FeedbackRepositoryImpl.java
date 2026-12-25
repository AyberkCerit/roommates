package com.roommates.interview;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import jakarta.persistence.EntityManager;

import org.springframework.stereotype.Repository;

@Repository
public class FeedbackRepositoryImpl implements FeedbackRepository {
    private final EntityManager entityManager;

    public FeedbackRepositoryImpl(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    public InterviewFeedback save(InterviewFeedback feedback) {
        entityManager.persist(feedback);
        return feedback;
    }

    @Override
    public Optional<InterviewFeedback> findById(Long id) {
        return Optional.ofNullable(entityManager.find(InterviewFeedback.class, id));
    }

    @Override
    public List<InterviewFeedback> findBySessionIdAndUserId(Long sessionId, Long userId) {
        return entityManager
                .createQuery("SELECT f FROM InterviewFeedback f "
                        + "LEFT JOIN FETCH f.author a LEFT JOIN FETCH f.receiver r "
                        + "WHERE f.session.id = :sessionId AND (a.id = :userId OR r.id = :userId) "
                        + "ORDER BY f.createdAt, f.id", InterviewFeedback.class)
                .setParameter("sessionId", sessionId)
                .setParameter("userId", userId)
                .getResultList();
    }

    @Override
    public boolean existsBySessionIdAndAuthorId(Long sessionId, Long authorId) {
        return entityManager
                .createQuery("SELECT COUNT(f) FROM InterviewFeedback f "
                        + "WHERE f.session.id = :sessionId AND f.author.id = :authorId", Long.class)
                .setParameter("sessionId", sessionId)
                .setParameter("authorId", authorId)
                .getSingleResult() > 0;
    }

    @Override
    public List<InterviewFeedback> findBySessionIdsAndUserId(Collection<Long> sessionIds, Long userId) {
        return entityManager
                .createQuery("SELECT f FROM InterviewFeedback f "
                        + "LEFT JOIN FETCH f.author a LEFT JOIN FETCH f.receiver r "
                        + "WHERE f.session.id IN :sessionIds AND (a.id = :userId OR r.id = :userId)",
                        InterviewFeedback.class)
                .setParameter("sessionIds", sessionIds)
                .setParameter("userId", userId)
                .getResultList();
    }
}
