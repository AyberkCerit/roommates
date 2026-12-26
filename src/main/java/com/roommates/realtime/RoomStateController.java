package com.roommates.realtime;

import java.security.Principal;

import org.springframework.messaging.handler.annotation.DestinationVariable;
import org.springframework.messaging.simp.annotation.SubscribeMapping;
import org.springframework.stereotype.Controller;

import com.roommates.realtime.dto.RoomStateResponse;

@Controller
public class RoomStateController {
    private final RoomStateService durumServisi;

    public RoomStateController(RoomStateService durumServisi) {
        this.durumServisi = durumServisi;
    }

    /** {@code /app/rooms/{roomId}/state} aboneliğine, yalnız abone olana, bir kez cevap verir. */
    @SubscribeMapping("/rooms/{roomId}/state")
    public RoomStateResponse state(@DestinationVariable Long roomId, Principal kimlik) {
        return durumServisi.state(roomId, Long.valueOf(kimlik.getName()));
    }
}
