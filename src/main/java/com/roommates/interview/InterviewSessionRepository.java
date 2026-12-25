package com.roommates.interview;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

import com.roommates.common.web.PageQuery;

public interface InterviewSessionRepository {
    InterviewSession save(InterviewSession session);

    /** Odası silinmiş oturum yalnız geçmişte görünür; burada yok sayılır. */
    Optional<InterviewSession> findById(Long id);

    /** Oturumun odası; varlığı yüklemez. Odası silinmiş oturum için boştur. */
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

    /** Odanın tamamlanmış oturumlarını odadan ayırır ve oda adını üzerlerine yazar. */
    int detachCompletedByRoomId(Long roomId, String roomName);

    /**
     * Kullanıcının mülakatçı veya aday olduğu tamamlanmış oturumlar, en yeni zaman önce; katılımcıları ve odası
     * birlikte yüklenir.
     */
    List<InterviewSession> findCompletedByParticipant(Long userId, PageQuery page);

    long countCompletedByParticipant(Long userId);

    /** Kullanıcının mülakatçı veya aday olduğu oturumların odaları. */
    List<Long> findRoomIdsByParticipant(Long userId);

    /** Kullanıcının mülakatçı veya aday olduğu, odası silinmiş oturumlar. */
    List<Long> findIdsWithoutRoomByParticipant(Long userId);

    /** Verilen oturumlardan iki kişisi de olmayanları siler; geri bildirimleri veritabanında birlikte gider. */
    int deleteWithoutPeople(Collection<Long> ids);

    /** Odanın iki kişisi de olmayan oturumlarını siler; geri bildirimleri veritabanında birlikte gider. */
    int deleteWithoutPeopleByRoomId(Long roomId);
}
