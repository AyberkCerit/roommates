package com.roommates.realtime;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.roommates.common.error.ForbiddenOperationException;
import com.roommates.common.error.ResourceNotFoundException;
import com.roommates.common.security.CurrentUser;
import com.roommates.room.RoomAccess;

/**
 * Adı geçmeyen her şey reddedilir. Abonelik yalnız aşağıdaki üç hedefedir (joker yok); oda hedefleri o anki
 * üyelik ister. İstemciden SEND şimdilik hiçbir adrese kabul edilmez: aracı adresine ({@code /topic},
 * {@code /queue}, {@code /user}) gönderilen kare sahte olay olurdu, {@code /app} altında da henüz eşleme yok.
 */
@Component
public class RoomSubscriptionInterceptor implements ChannelInterceptor {
    private static final String KENDI_HATA_KUYRUGU = "/user/queue/errors";
    private static final Pattern ODA_HEDEFI =
            Pattern.compile("(?:/topic/rooms/([1-9]\\d{0,17})/events|/app/rooms/([1-9]\\d{0,17})/state)");

    private final RoomAccess odaErisimi;
    private final TransactionTemplate okuma;

    public RoomSubscriptionInterceptor(RoomAccess odaErisimi, PlatformTransactionManager islemYoneticisi) {
        this.odaErisimi = odaErisimi;
        this.okuma = new TransactionTemplate(islemYoneticisi);
        this.okuma.setReadOnly(true);
    }

    @Override
    public Message<?> preSend(Message<?> kare, MessageChannel kanal) {
        SimpMessageHeaderAccessor basliklar =
                MessageHeaderAccessor.getAccessor(kare, SimpMessageHeaderAccessor.class);
        SimpMessageType tur = basliklar.getMessageType();
        if (tur == SimpMessageType.SUBSCRIBE) {
            aboneligiDenetle(basliklar);
        } else if (tur != SimpMessageType.CONNECT && tur != SimpMessageType.UNSUBSCRIBE
                && tur != SimpMessageType.DISCONNECT && tur != SimpMessageType.HEARTBEAT) {
            throw new StompRefusedException(StompRefusedException.IZIN_YOK);
        }
        return kare;
    }

    private void aboneligiDenetle(SimpMessageHeaderAccessor basliklar) {
        String hedef = basliklar.getDestination();
        if (KENDI_HATA_KUYRUGU.equals(hedef)) {
            return;
        }
        Matcher oda = ODA_HEDEFI.matcher(hedef == null ? "" : hedef);
        if (!oda.matches()) {
            throw new StompRefusedException(StompRefusedException.IZIN_YOK);
        }
        Long roomId = Long.valueOf(oda.group(1) != null ? oda.group(1) : oda.group(2));
        Long userId = CurrentUser.id((Authentication) basliklar.getUser());
        try {
            okuma.executeWithoutResult(durum -> odaErisimi.requireMember(roomId, userId));
        } catch (ResourceNotFoundException | ForbiddenOperationException hata) {
            // REST'teki metnin aynısı: olmayan oda 404, üye olunmayan oda 403.
            throw new StompRefusedException(hata.getMessage());
        }
    }
}
