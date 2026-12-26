package com.roommates.realtime;

import java.security.Principal;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.handler.annotation.DestinationVariable;
import org.springframework.messaging.handler.annotation.MessageExceptionHandler;
import org.springframework.messaging.simp.annotation.SendToUser;
import org.springframework.messaging.simp.annotation.SubscribeMapping;
import org.springframework.stereotype.Controller;

import com.roommates.common.error.DatabaseErrorSummary;
import com.roommates.realtime.dto.RoomStateResponse;

@Controller
public class RoomStateController {
    private static final Logger logYazici = LoggerFactory.getLogger(RoomStateController.class);

    private final RoomStateService durumServisi;

    public RoomStateController(RoomStateService durumServisi) {
        this.durumServisi = durumServisi;
    }

    /** {@code /app/rooms/{roomId}/state} aboneliğine, yalnız abone olana, bir kez cevap verir. */
    @SubscribeMapping("/rooms/{roomId}/state")
    public RoomStateResponse state(@DestinationVariable Long roomId, Principal kimlik) {
        return durumServisi.state(roomId, Long.valueOf(kimlik.getName()));
    }

    /** Abonelik denetlendikten sonra oda gitti ya da veritabanı okunamadı. */
    @MessageExceptionHandler
    @SendToUser(destinations = "/queue/errors", broadcast = false)
    public String failed(RuntimeException hata) {
        logYazici.warn("Oda durumu okunamadı: {}", DatabaseErrorSummary.of(hata));
        return "Oda durumu okunamadı";
    }
}
