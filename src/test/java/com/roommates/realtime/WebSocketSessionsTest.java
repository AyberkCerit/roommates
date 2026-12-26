package com.roommates.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.WebSocketSession;

class WebSocketSessionsTest {
    private final WebSocketSessions defter =
            new WebSocketSessions(Clock.systemUTC(), Duration.ofMinutes(1), 1, 1, 1, 1);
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

    private static WebSocketSession oturum(String id) {
        WebSocketSession oturum = mock(WebSocketSession.class);
        when(oturum.getId()).thenReturn(id);
        when(oturum.getAttributes()).thenReturn(Map.of());
        return oturum;
    }
}
