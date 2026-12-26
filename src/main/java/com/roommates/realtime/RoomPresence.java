package com.roommates.realtime;

import java.time.Clock;
import java.time.Instant;
import java.util.Set;

import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import com.roommates.common.event.PresenceChanged;
import com.roommates.common.event.RoomEvent;
import com.roommates.common.event.RoomEventType;
import com.roommates.room.OnlineMembers;

/**
 * Çevrimiçi üyeler. Kimin bağlı olduğunu yalnız {@link WebSocketSessions} tutar; burada ayrı bir kayıt yoktur.
 * Durum bellektedir: tek sunucu varsayılır, yeniden başlayınca herkes yeniden abone olana kadar çevrimdışıdır.
 */
@Component
public class RoomPresence implements OnlineMembers {
    private final WebSocketSessions baglantilar;
    private final RoomEventBroadcaster yayinci;
    private final Clock saat;

    public RoomPresence(WebSocketSessions baglantilar, RoomEventBroadcaster yayinci, Clock saat) {
        this.baglantilar = baglantilar;
        this.yayinci = yayinci;
        this.saat = saat;
    }

    @Override
    public Set<Long> onlineUserIds(Long roomId) {
        return baglantilar.onlineUserIds(roomId);
    }

    /**
     * Olay yayıncıya doğrudan verilir: değişim bir transaction'ın {@code afterCompletion} adımında da olabilir
     * (erişimin bitmesi) ve orada yayınlanan olayı transaction dinleyicisi hiç görmez.
     */
    @EventListener
    void publish(PresenceChange degisim) {
        yayinci.broadcast(new RoomEvent(RoomEventType.PRESENCE_CHANGED, degisim.roomId(), Instant.now(saat),
                new PresenceChanged(degisim.userId(), degisim.online())));
    }
}
