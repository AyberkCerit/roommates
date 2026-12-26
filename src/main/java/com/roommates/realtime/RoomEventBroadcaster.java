package com.roommates.realtime;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

import com.roommates.common.event.RoomEvent;

/**
 * Commit edilen oda olaylarını {@code /topic/rooms/{roomId}/events} adresine yayınlar (D9). Yayın isteğin iş
 * parçacığında yalnız kuyruğa bırakır; istemciye yazma giden kanalın iş parçacıklarındadır.
 */
@Component
public class RoomEventBroadcaster {
    private static final Logger logYazici = LoggerFactory.getLogger(RoomEventBroadcaster.class);

    private final SimpMessagingTemplate mesajci;

    public RoomEventBroadcaster(SimpMessagingTemplate mesajci) {
        this.mesajci = mesajci;
    }

    /**
     * {@code PHASE_CHANGED} transaction dışında yayınlanır ({@code fallbackExecution}). Yayın hatası commit
     * edilmiş isteği hataya çevirmez.
     */
    @TransactionalEventListener(fallbackExecution = true)
    public void broadcast(RoomEvent olay) {
        try {
            mesajci.convertAndSend("/topic/rooms/" + olay.roomId() + "/events", olay);
        } catch (RuntimeException hata) {
            // Hata mesajı gövdeyi taşıyabilir; yalnız sınıfı yazılır.
            logYazici.warn("Oda olayı yayınlanamadı: tür={}, oda={}, hata={}", olay.type(), olay.roomId(),
                    hata.getClass().getSimpleName());
        }
    }
}
