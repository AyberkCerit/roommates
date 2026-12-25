package com.roommates.message;

import java.util.List;
import java.util.Optional;

import jakarta.persistence.EntityManager;

import org.springframework.stereotype.Repository;

import com.roommates.common.web.PageQuery;

@Repository
public class MessageRepositoryImpl implements MessageRepository {
    private final EntityManager entityManager;

    public MessageRepositoryImpl(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Override
    public Message save(Message message) {
        entityManager.persist(message);
        return message;
    }

    @Override
    public Optional<Message> findById(Long id) {
        return Optional.ofNullable(entityManager.find(Message.class, id));
    }

    @Override
    public List<Message> findPageByRoomId(Long roomId, PageQuery page) {
        return entityManager
                .createQuery("SELECT m FROM Message m LEFT JOIN FETCH m.author "
                        + "WHERE m.room.id = :roomId ORDER BY m.sentAt DESC, m.id DESC", Message.class)
                .setParameter("roomId", roomId)
                .setFirstResult(page.offset())
                .setMaxResults(page.size())
                .getResultList();
    }

    @Override
    public long countByRoomId(Long roomId) {
        return entityManager
                .createQuery("SELECT COUNT(m) FROM Message m WHERE m.room.id = :roomId", Long.class)
                .setParameter("roomId", roomId)
                .getSingleResult();
    }

    @Override
    public void delete(Message message) {
        entityManager.remove(message);
    }

    @Override
    public int deleteByRoomId(Long roomId) {
        return entityManager
                .createQuery("DELETE FROM Message m WHERE m.room.id = :roomId")
                .setParameter("roomId", roomId)
                .executeUpdate();
    }

    @Override
    public List<Long> findRoomIdsByAuthorId(Long userId) {
        return entityManager
                .createQuery("SELECT DISTINCT e.room.id FROM Message e WHERE e.author.id = :userId", Long.class)
                .setParameter("userId", userId)
                .getResultList();
    }
}
