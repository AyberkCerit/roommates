package com.roommates.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;

import java.time.Instant;

import org.junit.jupiter.api.Test;
import org.springframework.messaging.MessageDeliveryException;
import org.springframework.messaging.simp.SimpMessagingTemplate;

import com.roommates.common.event.RoomEvent;
import com.roommates.common.event.RoomEventType;
import com.roommates.support.CapturedLogs;

class RoomEventBroadcasterTest {
    @Test
    void failedBroadcast_doesNotFailTheCommittedRequest_andLogsNoContent() {
        SimpMessagingTemplate mesajci = mock(SimpMessagingTemplate.class);
        doThrow(new MessageDeliveryException("gizli-metin")).when(mesajci)
                .convertAndSend(anyString(), any(Object.class));
        RoomEvent olay = new RoomEvent(RoomEventType.MESSAGE_CREATED, 42L, Instant.now(), "gizli-metin");

        try (CapturedLogs gunluk = new CapturedLogs(RoomEventBroadcaster.class.getName())) {
            assertThatCode(() -> new RoomEventBroadcaster(mesajci).broadcast(olay)).doesNotThrowAnyException();

            assertThat(gunluk.messages()).singleElement().asString()
                    .contains("MESSAGE_CREATED", "42", "MessageDeliveryException")
                    .doesNotContain("gizli-metin");
            assertThat(gunluk.events()).allMatch(kayit -> kayit.getThrowableProxy() == null);
        }
    }
}
