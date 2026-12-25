package com.roommates.message;

import java.util.List;
import java.util.Optional;

import com.roommates.common.web.PageQuery;

public interface MessageRepository {
    Message save(Message message);

    Optional<Message> findById(Long id);

    /** Odanın mesajları yazarlarıyla birlikte, en yeniden eskiye. */
    List<Message> findPageByRoomId(Long roomId, PageQuery page);

    long countByRoomId(Long roomId);

    void delete(Message message);

    int deleteByRoomId(Long roomId);

    /** Kullanıcının mesajı bulunan odalar. */
    List<Long> findRoomIdsByAuthorId(Long userId);
}
