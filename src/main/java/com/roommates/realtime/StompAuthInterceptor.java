package com.roommates.realtime;

import java.time.Instant;

import org.springframework.http.HttpHeaders;
import org.springframework.messaging.Message;
import org.springframework.messaging.MessageChannel;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.messaging.support.ChannelInterceptor;
import org.springframework.messaging.support.MessageHeaderAccessor;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.stereotype.Component;

import com.roommates.common.security.UserJwtAuthenticationConverter;

/**
 * Bağlantının kimliği yalnız CONNECT karesinin {@code Authorization} başlığından gelir; REST ile aynı çözücü ve
 * dönüştürücü kullanılır. Kabul edilmiş CONNECT'ten önce başka kare işlenmez.
 */
@Component
public class StompAuthInterceptor implements ChannelInterceptor {
    private static final String ON_EK = "Bearer ";

    private final JwtDecoder cozucu;
    private final UserJwtAuthenticationConverter donusturucu;
    private final WebSocketSessions baglantilar;

    public StompAuthInterceptor(JwtDecoder cozucu,
                                UserJwtAuthenticationConverter donusturucu,
                                WebSocketSessions baglantilar) {
        this.cozucu = cozucu;
        this.donusturucu = donusturucu;
        this.baglantilar = baglantilar;
    }

    @Override
    public Message<?> preSend(Message<?> kare, MessageChannel kanal) {
        SimpMessageHeaderAccessor basliklar =
                MessageHeaderAccessor.getAccessor(kare, SimpMessageHeaderAccessor.class);
        SimpMessageType tur = basliklar.getMessageType();
        // DISCONNECT'i bağlantı kapanınca sunucu da üretir; kalp atışı kare değildir.
        if (tur == SimpMessageType.DISCONNECT || tur == SimpMessageType.HEARTBEAT) {
            return kare;
        }
        if (tur == SimpMessageType.CONNECT) {
            dogrula(basliklar);
        } else if (basliklar.getUser() == null || !baglantilar.isActive(basliklar.getSessionId())) {
            throw new StompRefusedException(StompRefusedException.KIMLIK_GEREKLI);
        }
        return kare;
    }

    private void dogrula(SimpMessageHeaderAccessor basliklar) {
        String deger = basliklar.getFirstNativeHeader(HttpHeaders.AUTHORIZATION);
        if (deger == null || !deger.startsWith(ON_EK)) {
            throw new StompRefusedException(StompRefusedException.KIMLIK_GEREKLI);
        }
        try {
            Jwt token = cozucu.decode(deger.substring(ON_EK.length()));
            Long userId = Long.valueOf(token.getSubject());
            Instant bitis = token.getExpiresAt();
            if (!baglantilar.authenticate(basliklar.getSessionId(), userId, bitis)) {
                throw new StompRefusedException(StompRefusedException.IZIN_YOK);
            }
            try {
                basliklar.setUser(donusturucu.convert(token));
            } catch (AuthenticationException hata) {
                // Kullanıcı atanmadı: sonraki kareler de reddedilir; bağlantıyı ERROR karesi kapatır.
                throw new StompRefusedException(StompRefusedException.TOKEN_GECERSIZ);
            }
        } catch (JwtException | NumberFormatException hata) {
            throw new StompRefusedException(StompRefusedException.TOKEN_GECERSIZ);
        }
    }
}
