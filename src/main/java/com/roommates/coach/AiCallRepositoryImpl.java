package com.roommates.coach;

import java.time.Instant;

import jakarta.persistence.EntityManager;

import org.springframework.stereotype.Repository;

@Repository
public class AiCallRepositoryImpl implements AiCallRepository {
    private final EntityManager entityManager;

    public AiCallRepositoryImpl(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    public AiCall save(AiCall call) {
        entityManager.persist(call);
        return call;
    }

    @Override
    public long countUsed(Long userId, Instant from, Instant to, Instant pendingAfter) {
        return entityManager
                .createQuery("SELECT COUNT(c) FROM AiCall c WHERE c.user.id = :userId "
                        + "AND c.createdAt >= :from AND c.createdAt < :to "
                        + "AND (c.outcome = com.roommates.coach.AiCallOutcome.OK "
                        + "OR (c.outcome = com.roommates.coach.AiCallOutcome.PENDING "
                        + "AND c.createdAt > :pendingAfter))", Long.class)
                .setParameter("userId", userId)
                .setParameter("from", from)
                .setParameter("to", to)
                .setParameter("pendingAfter", pendingAfter)
                .getSingleResult();
    }

    @Override
    public int finish(Long id, AiCallOutcome outcome, long durationMs, Integer promptTokens,
                      Integer completionTokens) {
        return entityManager
                .createQuery("UPDATE AiCall c SET c.outcome = :outcome, c.durationMs = :durationMs, "
                        + "c.promptTokens = :promptTokens, c.completionTokens = :completionTokens "
                        + "WHERE c.id = :id")
                .setParameter("outcome", outcome)
                .setParameter("durationMs", durationMs)
                .setParameter("promptTokens", promptTokens)
                .setParameter("completionTokens", completionTokens)
                .setParameter("id", id)
                .executeUpdate();
    }
}
