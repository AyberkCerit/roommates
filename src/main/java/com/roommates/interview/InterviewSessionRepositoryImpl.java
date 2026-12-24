package com.roommates.interview;

import java.util.List;
import java.util.Optional;

import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;

import org.springframework.stereotype.Repository;

import com.roommates.common.web.PageQuery;

@Repository
public class InterviewSessionRepositoryImpl implements InterviewSessionRepository {
    private static final String ARAMA_KOSULU = "WHERE (:roomId IS NULL OR i.room.id = :roomId) "
            + "AND (:status IS NULL OR i.status = :status) "
            + "AND EXISTS (SELECT m.id FROM RoomMembership m WHERE m.room = i.room AND m.user.id = :userId) ";

    private final EntityManager entityManager;

    public InterviewSessionRepositoryImpl(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    public InterviewSession save(InterviewSession session) {
        entityManager.persist(session);
        return session;
    }

    @Override
    public Optional<InterviewSession> findById(Long id) {
        InterviewSession mulakat = entityManager.find(InterviewSession.class, id);
        return Optional.ofNullable(mulakat);
    }

    @Override
    public Optional<Long> findRoomId(Long id) {
        return entityManager
                .createQuery("SELECT i.room.id FROM InterviewSession i WHERE i.id = :id", Long.class)
                .setParameter("id", id)
                .getResultList().stream()
                .findFirst();
    }

    @Override
    public List<InterviewSession> findAll() {
        return entityManager
                .createQuery("SELECT i FROM InterviewSession i ORDER BY i.id", InterviewSession.class)
                .getResultList();
    }

    @Override
    public InterviewSession update(InterviewSession session) {
        return entityManager.merge(session);
    }

    @Override
    public void delete(InterviewSession session) {
        entityManager.remove(session);
    }

    @Override
    public List<InterviewSession> search(Long roomId, InterviewStatus status, Long userId, PageQuery page,
                                         String orderBy) {
        TypedQuery<InterviewSession> sorgu = entityManager.createQuery(
                "SELECT i FROM InterviewSession i JOIN FETCH i.interviewer JOIN FETCH i.candidate "
                        + ARAMA_KOSULU + "ORDER BY " + orderBy, InterviewSession.class);
        return aramaDegerleriniBagla(sorgu, roomId, status, userId)
                .setFirstResult(page.offset())
                .setMaxResults(page.size())
                .getResultList();
    }

    @Override
    public long count(Long roomId, InterviewStatus status, Long userId) {
        TypedQuery<Long> sorgu = entityManager.createQuery(
                "SELECT COUNT(i) FROM InterviewSession i " + ARAMA_KOSULU, Long.class);
        return aramaDegerleriniBagla(sorgu, roomId, status, userId).getSingleResult();
    }

    @Override
    public int deleteByRoomId(Long roomId) {
        return entityManager
                .createQuery("DELETE FROM InterviewSession i WHERE i.room.id = :roomId")
                .setParameter("roomId", roomId)
                .executeUpdate();
    }

    private <T> TypedQuery<T> aramaDegerleriniBagla(TypedQuery<T> sorgu, Long roomId, InterviewStatus status,
                                                    Long userId) {
        return sorgu
                .setParameter("roomId", roomId)
                .setParameter("status", status)
                .setParameter("userId", userId);
    }
}
