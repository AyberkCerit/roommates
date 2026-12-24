package com.roommates.interview;

import java.util.List;
import java.util.Optional;

import com.roommates.common.web.PageQuery;

public interface InterviewSessionRepository {
    InterviewSession save(InterviewSession session);

    Optional<InterviewSession> findById(Long id);

    /** Oturumun odası; varlığı yüklemez. */
    Optional<Long> findRoomId(Long id);

    List<InterviewSession> findAll();

    InterviewSession update(InterviewSession session);

    void delete(InterviewSession session);

    /**
     * Yalnız {@code userId} kullanıcısının üyesi olduğu odalarda arar; mülakatçı ve aday birlikte yüklenir.
     *
     * @param roomId  {@code null} ise bütün odaları
     * @param status  {@code null} ise bütün durumlar
     * @param orderBy sıralama ifadesi; takma ad {@code i}
     */
    List<InterviewSession> search(Long roomId, InterviewStatus status, Long userId, PageQuery page, String orderBy);

    long count(Long roomId, InterviewStatus status, Long userId);

    int deleteByRoomId(Long roomId);
}
