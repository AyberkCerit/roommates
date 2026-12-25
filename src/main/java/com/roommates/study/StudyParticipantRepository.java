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
}
