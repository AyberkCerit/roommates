package com.roommates.common.event;

import java.time.Instant;

/**
 * Odada olan bir değişiklik; {@code ApplicationEventPublisher} ile değişiklikten sonra, onun transaction'ı içinde
 * yayınlanır. Dinleyici {@code AFTER_COMMIT} kullanmalıdır: geri alınan işlemin olayı kimseye gitmez.
 *
 * <p>Gövde odanın bütün üyelerine gidebilir: varlık, davet kodu, e-posta, mülakat sorusu veya koç metni taşımaz.
 *
 * @param payload türe göre {@code MessageResponse}, silinen mesajın numarası, bu paketteki bir kayıt,
 *                {@code PhaseChanged}, {@code PlaybackResponse} ya da {@code null}
 */
public record RoomEvent(RoomEventType type, Long roomId, Instant at, Object payload) {
    /** Gövde mesaj içeriği taşıyabilir; olayı yazan bir günlük satırına girmez. */
    @Override
    public String toString() {
        return "RoomEvent[type=" + type + ", roomId=" + roomId + ", at=" + at + "]";
    }
}
