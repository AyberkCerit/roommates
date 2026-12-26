package com.roommates.realtime;

import java.time.Instant;
import java.util.Arrays;
import java.util.Set;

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
    private static final Set<String> SURUMLER = Set.of("1.0", "1.1", "1.2");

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
        // Token okunur okunmaz kareden çıkarılır: hata yollarında kareyi yazan bir günlük satırı onu taşımasın.
        String yetkilendirme = basliklar.getFirstNativeHeader(HttpHeaders.AUTHORIZATION);
        if (yetkilendirme != null) {
            // Sunucunun kendi ürettiği DISCONNECT'in başlıkları değiştirilemez; onda bu başlık zaten yoktur.
            basliklar.removeNativeHeader(HttpHeaders.AUTHORIZATION);
        }
        // DISCONNECT'i bağlantı kapanınca sunucu da üretir; kalp atışı kare değildir.
        if (tur == SimpMessageType.DISCONNECT || tur == SimpMessageType.HEARTBEAT) {
            return kare;
        }
        if (baglantilar.hasDisconnected(basliklar.getSessionId())) {
            return null;
        }
        if (tur == SimpMessageType.CONNECT) {
            surumuDenetle(basliklar);
            dogrula(basliklar, yetkilendirme);
        } else if (basliklar.getUser() == null || !baglantilar.isActive(basliklar.getSessionId())) {
            throw new StompRefusedException(StompRefusedException.KIMLIK_GEREKLI);
        }
        return kare;
    }

    // Spring desteklemediği sürümü CONNECTED'ı yazarken fark eder; istemciye cevap gitmez.
    private void surumuDenetle(SimpMessageHeaderAccessor basliklar) {
        String surumler = basliklar.getFirstNativeHeader("accept-version");
        if (surumler == null || Arrays.stream(surumler.split(",")).noneMatch(SURUMLER::contains)) {
            throw new StompRefusedException("Desteklenmeyen STOMP sürümü");
        }
    }

    private void dogrula(SimpMessageHeaderAccessor basliklar, String deger) {
        if (deger == null || !deger.startsWith(ON_EK)) {
            throw new StompRefusedException(StompRefusedException.KIMLIK_GEREKLI);
        }
        try {
            Jwt token = cozucu.decode(deger.substring(ON_EK.length()));
            Long userId = Long.valueOf(token.getSubject());
            Instant bitis = token.getExpiresAt();
            baglantilar.authenticate(basliklar.getSessionId(), userId, bitis);
            try {
                basliklar.setUser(donusturucu.convert(token));
            } catch (AuthenticationException hata) {
                // Kullanıcı atanmadı: sonraki kareler de reddedilir; bağlantıyı ERROR karesi kapatır.
                throw new StompRefusedException(StompRefusedException.TOKEN_GECERSIZ);
            }
            baglantilar.accept(basliklar.getSessionId());
        } catch (JwtException | NumberFormatException hata) {
            throw new StompRefusedException(StompRefusedException.TOKEN_GECERSIZ);
        }
    }
}
