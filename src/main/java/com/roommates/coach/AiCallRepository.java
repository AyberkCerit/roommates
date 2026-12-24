package com.roommates.coach;

import java.time.Instant;

public interface AiCallRepository {
    AiCall save(AiCall call);

    /**
     * Kullanıcının {@code [from, to)} aralığında sınırdan düşen çağrıları: başarılı olanlar ve
     * {@code pendingAfter}'dan sonra başlayıp henüz sonuçlanmayanlar. Daha eski PENDING satırın isteği artık
     * yaşamıyordur (sunucu ölmüş ya da sonuç yazılamamıştır).
     */
    long countUsed(Long userId, Instant from, Instant to, Instant pendingAfter);

    /**
     * Çağrının sonucunu yazar.
     *
     * @return yazılan satır sayısı; hesap bu arada silindiyse satır da silinmiştir ve 0 döner
     */
    int finish(Long id, AiCallOutcome outcome, long durationMs, Integer promptTokens, Integer completionTokens);
}
