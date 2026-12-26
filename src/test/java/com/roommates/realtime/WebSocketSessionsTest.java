package com.roommates.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

import jakarta.websocket.Session;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.adapter.NativeWebSocketSession;

class WebSocketSessionsTest {
    private final WebSocketSessions defter =
            new WebSocketSessions(Clock.systemUTC(), Duration.ofMinutes(1), 1, 1, 1, 1, Duration.ZERO);
    private final WebSocketHandler alttaki = mock(WebSocketHandler.class);
    private final WebSocketHandler isleyici = defter.decorate(alttaki);

    @AfterEach
    void kapat() {
        defter.shutdown();
    }

    // El sıkışmadaki ön denetimi aynı anda geçenleri bu sayım durdurur.
    @Test
    void connectionBeyondTheLimit_isClosedAndNeverReachesTheStompHandler() throws Exception {
        WebSocketSession birinci = oturum("1");
        WebSocketSession ikinci = oturum("2");

        isleyici.afterConnectionEstablished(birinci);
        isleyici.afterConnectionEstablished(ikinci);
        isleyici.afterConnectionClosed(ikinci, CloseStatus.POLICY_VIOLATION);

        verify(ikinci).close(CloseStatus.POLICY_VIOLATION.withReason(WebSocketSessions.SINIR_DOLU));
        verify(alttaki).afterConnectionEstablished(any());
        verify(alttaki, never()).afterConnectionClosed(any(), any());
        assertThat(defter.connectionCount()).isEqualTo(1);

        isleyici.afterConnectionClosed(birinci, CloseStatus.NORMAL);
        assertThat(defter.connectionCount()).isZero();
        assertThat(defter.timerCount()).isZero();
    }

    // Kapatılmasına karar verilen soket, arabellekleriyle birlikte bırakılana kadar kullanıcının yerini tutar.
    @Test
    void placeOfAUser_isFreedOnlyWhenTheConnectionIsReleased() throws Exception {
        WebSocketSessions ikiYerli =
                new WebSocketSessions(Clock.systemUTC(), Duration.ofMinutes(1), 3, 3, 1, 1, Duration.ZERO);
        WebSocketHandler sayan = ikiYerli.decorate(alttaki);
        WebSocketSession eski = oturum("1");
        sayan.afterConnectionEstablished(eski);
        sayan.afterConnectionEstablished(oturum("2"));
        ikiYerli.authenticate("1", 7L, Instant.now().plusSeconds(60));

        ikiYerli.closeForUser(7L);

        assertThatThrownBy(() -> ikiYerli.authenticate("2", 7L, Instant.now().plusSeconds(60)))
                .isInstanceOf(StompRefusedException.class);
        sayan.afterConnectionClosed(eski, CloseStatus.POLICY_VIOLATION);
        ikiYerli.authenticate("2", 7L, Instant.now().plusSeconds(60));
        ikiYerli.shutdown();
    }

    // Tomcat, kapattığı soketi istemci cevap verene ya da süre dolana kadar tutar.
    @Test
    void connectionClosedByTheServer_countsInTheTotalForAWhileLonger() throws Exception {
        WebSocketSessions tekYerli =
                new WebSocketSessions(Clock.systemUTC(), Duration.ofMillis(200), 1, 1, 1, 1, Duration.ofSeconds(2));
        WebSocketHandler sayan = tekYerli.decorate(alttaki);
        NativeWebSocketSession sessiz = mock(NativeWebSocketSession.class);
        when(sessiz.getId()).thenReturn("1");
        Session tomcat = mock(Session.class);
        Map<String, Object> ozellikler = new HashMap<>();
        when(tomcat.getUserProperties()).thenReturn(ozellikler);
        when(sessiz.getNativeSession(Session.class)).thenReturn(tomcat);
        sayan.afterConnectionEstablished(sessiz);
        assertThat(ozellikler).containsEntry("org.apache.tomcat.websocket.SESSION_CLOSE_TIMEOUT", 5_000L)
                .containsEntry("org.apache.tomcat.websocket.BLOCKING_SEND_TIMEOUT", 5_000L);

        // Bağlanma süresi dolar, sunucu kapatır, Tomcat kapanışı bildirir.
        verify(sessiz, timeout(5_000)).close(CloseStatus.POLICY_VIOLATION);
        sayan.afterConnectionClosed(sessiz, CloseStatus.POLICY_VIOLATION);

        assertThat(tekYerli.connectionCount()).isZero();
        assertThat(tekYerli.isFull()).isTrue();
        Instant son = Instant.now().plusSeconds(10);
        while (tekYerli.isFull() && Instant.now().isBefore(son)) {
            Thread.onSpinWait();
        }
        assertThat(tekYerli.isFull()).isFalse();
        tekYerli.shutdown();
    }

    private static WebSocketSession oturum(String id) {
        WebSocketSession oturum = mock(WebSocketSession.class);
        when(oturum.getId()).thenReturn(id);
        when(oturum.getAttributes()).thenReturn(Map.of());
        return oturum;
    }
}
