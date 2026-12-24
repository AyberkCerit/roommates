package com.roommates.coach;

import java.time.Instant;

public interface AiCallRepository {
    AiCall save(AiCall call);

    /** Kullanıcının {@code [from, to)} aralığında sınırdan düşen çağrıları: süren ve başarılı olanlar. */
    long countUsed(Long userId, Instant from, Instant to);

    /**
     * Çağrının sonucunu yazar.
     *
     * @return yazılan satır sayısı; hesap bu arada silindiyse satır da silinmiştir ve 0 döner
     */
    int finish(Long id, AiCallOutcome outcome, long durationMs, Integer promptTokens, Integer completionTokens);
}
