package com.roommates.interview;

import java.util.Collection;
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

    // Yol ifadesiyle (i.interviewer.id) birleştirme yapılmaz; boş kalan taraf satırı düşürmez.
    private static final String KATILDIGI = "WHERE (i.interviewer.id = :userId OR i.candidate.id = :userId) "
            + "AND i.status = com.roommates.interview.InterviewStatus.COMPLETED ";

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
        return Optional.ofNullable(mulakat).filter(bulunan -> bulunan.getRoom() != null);
    }

    @Override
    public Optional<Long> findRoomId(Long id) {
        return entityManager
                .createQuery("SELECT i.room.id FROM InterviewSession i WHERE i.id = :id AND i.room IS NOT NULL",
                        Long.class)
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
                "SELECT i FROM InterviewSession i LEFT JOIN FETCH i.interviewer LEFT JOIN FETCH i.candidate "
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

    @Override
    public int detachCompletedByRoomId(Long roomId, String roomName) {
        return entityManager
                .createQuery("UPDATE InterviewSession i SET i.room = NULL, i.roomName = :roomName "
                        + "WHERE i.room.id = :roomId "
                        + "AND i.status = com.roommates.interview.InterviewStatus.COMPLETED")
                .setParameter("roomName", roomName)
                .setParameter("roomId", roomId)
                .executeUpdate();
    }

    @Override
    public List<InterviewSession> findCompletedByParticipant(Long userId, PageQuery page) {
        return entityManager
                .createQuery("SELECT i FROM InterviewSession i LEFT JOIN FETCH i.interviewer "
                        + "LEFT JOIN FETCH i.candidate LEFT JOIN FETCH i.room " + KATILDIGI
                        + "ORDER BY i.scheduledAt DESC, i.id DESC", InterviewSession.class)
                .setParameter("userId", userId)
                .setFirstResult(page.offset())
                .setMaxResults(page.size())
                .getResultList();
    }

    @Override
    public long countCompletedByParticipant(Long userId) {
        return entityManager
                .createQuery("SELECT COUNT(i) FROM InterviewSession i " + KATILDIGI, Long.class)
                .setParameter("userId", userId)
                .getSingleResult();
    }

    private <T> TypedQuery<T> aramaDegerleriniBagla(TypedQuery<T> sorgu, Long roomId, InterviewStatus status,
                                                    Long userId) {
        return sorgu
                .setParameter("roomId", roomId)
                .setParameter("status", status)
                .setParameter("userId", userId);
    }

    @Override
    public List<Long> findRoomIdsByParticipant(Long userId) {
        return entityManager
                .createQuery("SELECT DISTINCT i.room.id FROM InterviewSession i "
                        + "WHERE i.room IS NOT NULL AND (i.interviewer.id = :userId OR i.candidate.id = :userId)",
                        Long.class)
                .setParameter("userId", userId)
                .getResultList();
    }

    @Override
    public List<Long> findIdsWithoutRoomByParticipant(Long userId) {
        return entityManager
                .createQuery("SELECT i.id FROM InterviewSession i "
                        + "WHERE i.room IS NULL AND (i.interviewer.id = :userId OR i.candidate.id = :userId)",
                        Long.class)
                .setParameter("userId", userId)
                .getResultList();
    }

    @Override
    public int deleteWithoutPeople(Collection<Long> ids) {
        return entityManager
                .createQuery("DELETE FROM InterviewSession i "
                        + "WHERE i.id IN :ids AND i.interviewer IS NULL AND i.candidate IS NULL")
                .setParameter("ids", ids)
                .executeUpdate();
    }

    @Override
    public int deleteWithoutPeopleByRoomId(Long roomId) {
        return entityManager
                .createQuery("DELETE FROM InterviewSession i "
                        + "WHERE i.room.id = :roomId AND i.interviewer IS NULL AND i.candidate IS NULL")
                .setParameter("roomId", roomId)
                .executeUpdate();
    }
}
