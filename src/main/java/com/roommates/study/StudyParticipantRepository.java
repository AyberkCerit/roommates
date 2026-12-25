package com.roommates.study;

import java.util.List;
import java.util.Optional;

public interface StudyParticipantRepository {
    StudyParticipant save(StudyParticipant participant);

    /** Kullanıcının şu an içinde olduğu oturumun odası; varlık yüklemez. */
    Optional<Long> findActiveRoomId(Long userId);

    /** Kullanıcının açık katılımı, oturumuyla birlikte. */
    Optional<StudyParticipant> findActiveByUserId(Long userId);

    List<StudyParticipant> findOpenBySessionId(Long sessionId);

    /** Oturumun bütün katılımları, kullanıcılarıyla birlikte, yazılma (id) sırasında; saate güvenilmez. */
    List<StudyParticipant> findBySessionId(Long sessionId);

    /** Odanın oturumlarındaki bütün katılımlar, oturumlarıyla birlikte, yazılma sırasında. */
    List<StudyParticipant> findByRoomId(Long roomId);

    /** Kullanıcının bütün katılımları, oturum ve odalarıyla birlikte, yazılma sırasında. */
    List<StudyParticipant> findHistoryByUserId(Long userId);

    /** Kullanıcının katılım satırı olan oturumların odaları. */
    List<Long> findRoomIdsByUserId(Long userId);

    void flush();
}
