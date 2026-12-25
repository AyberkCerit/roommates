package com.roommates.interview;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.roommates.common.error.InvalidRequestException;
import com.roommates.interview.dto.FeedbackRequest;
import com.roommates.interview.dto.FeedbackResponse;
import com.roommates.room.Room;
import com.roommates.room.RoomAccess;
import com.roommates.user.User;

class FeedbackServiceTest {
    private static final Instant YAZILDI = Instant.parse("2001-01-01T12:00:00Z");

    /** Düzenleme süresi tam 24 saat dahil; bir mikrosaniye sonrası kapalıdır. */
    @ParameterizedTest
    @CsvSource({"PT23H59M59.999999S, true", "PT24H, true", "PT24H0.000001S, false"})
    void update_isAllowedUntilExactly24Hours(Duration gecen, boolean kabul) {
        FeedbackRepository geriBildirimDeposu = mock(FeedbackRepository.class);
        InterviewSessionRepository mulakatDeposu = mock(InterviewSessionRepository.class);
        InterviewSession mulakat = mock(InterviewSession.class);
        User yazar = mock(User.class);
        when(yazar.getId()).thenReturn(2L);
        when(mulakat.getId()).thenReturn(4L);
        when(mulakat.getRoom()).thenReturn(mock(Room.class));
        when(mulakat.isParticipant(2L)).thenReturn(true);
        when(mulakatDeposu.findRoomId(4L)).thenReturn(Optional.of(1L));
        when(mulakatDeposu.findById(4L)).thenReturn(Optional.of(mulakat));
        when(geriBildirimDeposu.findById(7L)).thenReturn(Optional.of(
                new InterviewFeedback(mulakat, yazar, null, 3, 3, 3, null, YAZILDI)));
        FeedbackService servis = new FeedbackServiceImpl(geriBildirimDeposu,
                new ParticipantAccess(mulakatDeposu, mock(RoomAccess.class)),
                Clock.fixed(YAZILDI.plus(gecen), ZoneOffset.UTC));
        FeedbackRequest istek = new FeedbackRequest(5, 4, 3, "Yeni");

        if (!kabul) {
            assertThatThrownBy(() -> servis.update(4L, 7L, istek, 2L)).isInstanceOf(InvalidRequestException.class);
            return;
        }
        FeedbackResponse cevap = servis.update(4L, 7L, istek, 2L);

        assertThat(cevap.technical()).isEqualTo(5);
        assertThat(cevap.editedAt()).isEqualTo(YAZILDI.plus(gecen));
        assertThat(cevap.receiverId()).isNull();
        assertThat(cevap.receiverName()).isEqualTo("Silinmiş kullanıcı");
    }
}
