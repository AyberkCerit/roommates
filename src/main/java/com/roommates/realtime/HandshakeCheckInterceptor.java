package com.roommates.realtime;

import java.io.IOException;
import java.util.Arrays;
import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.http.server.ServletServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.server.HandshakeInterceptor;

import com.roommates.common.error.ErrorResponseWriter;

/**
 * WebSocket el sıkışması olmayan ya da bağlantı sınırı doluyken gelen {@code /ws} isteğine ortak hata gövdesiyle
 * cevap verir (SRS §4.4); Spring'in kendi cevabı düz İngilizce metindir. Koşulları onunkilerle aynıdır.
 */
@Component
public class HandshakeCheckInterceptor implements HandshakeInterceptor {
    private static final String SURUM_BASLIGI = "Sec-WebSocket-Version";
    private static final String SURUM = "13";

    private final ErrorResponseWriter hataYazici;

    private final WebSocketSessions baglantilar;

    public HandshakeCheckInterceptor(ErrorResponseWriter hataYazici, WebSocketSessions baglantilar) {
        this.hataYazici = hataYazici;
        this.baglantilar = baglantilar;
    }

    @Override
    public boolean beforeHandshake(ServerHttpRequest istek, ServerHttpResponse cevap, WebSocketHandler isleyici,
                                   Map<String, Object> oturumNitelikleri) throws IOException {
        HttpServletRequest gelen = ((ServletServerHttpRequest) istek).getServletRequest();
        HttpServletResponse giden = ((ServletServerHttpResponse) cevap).getServletResponse();
        String baglanti = gelen.getHeader(HttpHeaders.CONNECTION);
        if (!"websocket".equalsIgnoreCase(gelen.getHeader(HttpHeaders.UPGRADE)) || baglanti == null
                || Arrays.stream(baglanti.split(",")).noneMatch(deger -> "upgrade".equalsIgnoreCase(deger.strip()))) {
            return reddet(gelen, giden, HttpStatus.BAD_REQUEST, "WebSocket el sıkışması geçersiz");
        }
        if (!SURUM.equals(gelen.getHeader(SURUM_BASLIGI))) {
            giden.setHeader(SURUM_BASLIGI, SURUM);
            return reddet(gelen, giden, HttpStatus.UPGRADE_REQUIRED,
                    "Desteklenmeyen WebSocket sürümü; 13 kullanın");
        }
        if (gelen.getHeader("Sec-WebSocket-Key") == null) {
            return reddet(gelen, giden, HttpStatus.BAD_REQUEST, "WebSocket el sıkışması geçersiz");
        }
        // Bağlantı açılıp kapatılmadan geri çevrilir: kapatılan da sunucuda bir süre yer tutardı. Aynı anda
        // gelenler bunu birlikte geçebilir; kesin sayım WebSocketSessions'tadır.
        if (baglantilar.isFull()) {
            return reddet(gelen, giden, HttpStatus.SERVICE_UNAVAILABLE, WebSocketSessions.SINIR_DOLU);
        }
        return true;
    }

    @Override
    public void afterHandshake(ServerHttpRequest istek, ServerHttpResponse cevap, WebSocketHandler isleyici,
                               Exception hata) {
        // Yapılacak bir şey yok.
    }

    private boolean reddet(HttpServletRequest istek, HttpServletResponse cevap, HttpStatus durum, String mesaj)
            throws IOException {
        hataYazici.write(cevap, durum, mesaj, istek.getRequestURI());
        return false;
    }
}
