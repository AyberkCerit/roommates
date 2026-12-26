package com.roommates.study;

import java.util.List;
import java.util.Optional;

import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;

import org.springframework.stereotype.Repository;

import com.roommates.common.web.PageQuery;

@Repository
public class StudySessionRepositoryImpl implements StudySessionRepository {
    private static final String ARAMA_KOSULU = "WHERE (:roomId IS NULL OR s.room.id = :roomId) "
            + "AND (:status IS NULL OR s.status = :status) "
            + "AND EXISTS (SELECT m.id FROM RoomMembership m WHERE m.room = s.room AND m.user.id = :userId) ";

    private final EntityManager entityManager;

    public StudySessionRepositoryImpl(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    public StudySession save(StudySession session) {
        entityManager.persist(session);
        return session;
    }

    @Override
    public Optional<StudySession> findById(Long id) {
        StudySession oturum = entityManager.find(StudySession.class, id);
        return Optional.ofNullable(oturum);
    }

    @Override
    public Optional<Long> findRoomId(Long id) {
        return entityManager
                .createQuery("SELECT s.room.id FROM StudySession s WHERE s.id = :id", Long.class)
                .setParameter("id", id)
                .getResultList().stream()
                .findFirst();
    }

    @Override
    public Optional<StudySessionStatus> findStatus(Long id) {
        return entityManager
                .createQuery("SELECT s.status FROM StudySession s WHERE s.id = :id", StudySessionStatus.class)
                .setParameter("id", id)
                .getResultList().stream()
                .findFirst();
    }

    @Override
    public boolean existsByRoomIdAndStatus(Long roomId, StudySessionStatus status) {
        return !entityManager
                .createQuery("SELECT s.id FROM StudySession s WHERE s.room.id = :roomId AND s.status = :status",
                        Long.class)
                .setParameter("roomId", roomId)
                .setParameter("status", status)
                .setMaxResults(1)
                .getResultList()
                .isEmpty();
    }

    @Override
    public Optional<StudySession> findRunningByRoomId(Long roomId) {
        return entityManager
                .createQuery("SELECT s FROM StudySession s WHERE s.room.id = :roomId AND s.status = :status "
                        + "ORDER BY s.id", StudySession.class)
                .setParameter("roomId", roomId)
                .setParameter("status", StudySessionStatus.RUNNING)
                .setMaxResults(1)
                .getResultList().stream()
                .findFirst();
    }

    @Override
    public List<StudySession> findAll() {
        return entityManager
                .createQuery("SELECT s FROM StudySession s ORDER BY s.id", StudySession.class)
                .getResultList();
    }

    @Override
    public StudySession update(StudySession session) {
        return entityManager.merge(session);
    }

    @Override
    public void delete(StudySession session) {
        entityManager.remove(session);
    }

    @Override
    public List<StudySession> search(Long roomId, StudySessionStatus status, Long userId, PageQuery page,
                                     String orderBy) {
        TypedQuery<StudySession> sorgu = entityManager.createQuery(
                "SELECT s FROM StudySession s " + ARAMA_KOSULU + "ORDER BY " + orderBy, StudySession.class);
        return aramaDegerleriniBagla(sorgu, roomId, status, userId)
                .setFirstResult(page.offset())
                .setMaxResults(page.size())
                .getResultList();
    }

    @Override
    public long count(Long roomId, StudySessionStatus status, Long userId) {
        TypedQuery<Long> sorgu = entityManager.createQuery(
                "SELECT COUNT(s) FROM StudySession s " + ARAMA_KOSULU, Long.class);
        return aramaDegerleriniBagla(sorgu, roomId, status, userId).getSingleResult();
    }

    @Override
    public List<StudySession> findByStatus(StudySessionStatus status) {
        return entityManager
                .createQuery("SELECT s FROM StudySession s WHERE s.status = :status ORDER BY s.id",
                        StudySession.class)
                .setParameter("status", status)
                .getResultList();
    }

    @Override
    public int deleteByRoomId(Long roomId) {
        return entityManager
                .createQuery("DELETE FROM StudySession s WHERE s.room.id = :roomId")
                .setParameter("roomId", roomId)
                .executeUpdate();
    }

    private <T> TypedQuery<T> aramaDegerleriniBagla(TypedQuery<T> sorgu, Long roomId, StudySessionStatus status,
                                                    Long userId) {
        return sorgu
                .setParameter("roomId", roomId)
                .setParameter("status", status)
                .setParameter("userId", userId);
    }
}
