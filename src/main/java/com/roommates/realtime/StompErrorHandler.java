package com.roommates.realtime;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageDeliveryException;
import org.springframework.messaging.simp.stomp.StompCommand;
import org.springframework.messaging.simp.stomp.StompHeaderAccessor;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.web.socket.messaging.StompSubProtocolErrorHandler;

import com.roommates.common.error.DatabaseErrorSummary;

/**
 * ERROR karesi yalnız reddin kısa metnini taşır. Spring'in varsayılanı hata mesajını olduğu gibi yazar; içinde
 * kanal adı ve sınıf adları olur.
 */
class StompErrorHandler extends StompSubProtocolErrorHandler {
    private static final Logger logYazici = LoggerFactory.getLogger(StompErrorHandler.class);

    @Override
    public Message<byte[]> handleClientMessageProcessingError(Message<byte[]> istemciKaresi, Throwable hata) {
        StompHeaderAccessor basliklar = StompHeaderAccessor.create(StompCommand.ERROR);
        basliklar.setMessage(metin(hata));
        basliklar.setLeaveMutable(true);
        return MessageBuilder.createMessage(new byte[0], basliklar.getMessageHeaders());
    }

    private static String metin(Throwable hata) {
        for (Throwable neden = hata; neden != null; neden = neden.getCause()) {
            if (neden instanceof StompRefusedException) {
                return neden.getMessage();
            }
        }
        // Kare işlenirken çıkan hata sunucununkidir; bozuk ya da sırasız kare istemcinindir.
        if (hata instanceof MessageDeliveryException) {
            logYazici.warn("STOMP karesi işlenemedi: {}", DatabaseErrorSummary.of(hata));
        } else {
            logYazici.debug("STOMP karesi reddedildi: {}", hata.getClass().getSimpleName());
        }
        return "İstek işlenemedi";
    }
}
