package com.roommates.study;

import java.util.List;
import java.util.Optional;

import com.roommates.common.web.PageQuery;

public interface StudySessionRepository {
    StudySession save(StudySession session);

    Optional<StudySession> findById(Long id);

    /** Oturumun odası; varlığı yüklemez. */
    Optional<Long> findRoomId(Long id);

    /** Oturumun durumu; varlığı yüklemez. */
    Optional<StudySessionStatus> findStatus(Long id);

    boolean existsByRoomIdAndStatus(Long roomId, StudySessionStatus status);

    /** Odada en fazla bir oturum çalışır. */
    Optional<StudySession> findRunningByRoomId(Long roomId);

    List<StudySession> findAll();

    StudySession update(StudySession session);

    void delete(StudySession session);

    /**
     * Yalnız {@code userId} kullanıcısının üyesi olduğu odalarda arar.
     *
     * @param roomId  {@code null} ise bütün odaları
     * @param status  {@code null} ise bütün durumlar
     * @param orderBy sıralama ifadesi; takma ad {@code s}
     */
    List<StudySession> search(Long roomId, StudySessionStatus status, Long userId, PageQuery page, String orderBy);

    long count(Long roomId, StudySessionStatus status, Long userId);

    List<StudySession> findByStatus(StudySessionStatus status);

    int deleteByRoomId(Long roomId);
}
