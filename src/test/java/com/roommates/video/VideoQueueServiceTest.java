package com.roommates.video;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import org.springframework.context.ApplicationEventPublisher;

import com.roommates.common.error.InvalidRequestException;
import com.roommates.room.Room;
import com.roommates.room.RoomAccess;
import com.roommates.room.RoomMembership;
import com.roommates.room.RoomRole;
import com.roommates.room.RoomType;
import com.roommates.user.User;
import com.roommates.video.dto.VideoCreateRequest;
import com.roommates.video.dto.VideoPatchRequest;

/** Kuyrukta 3 video varken moderatörün yaptığı sıra değişiklikleri. */
@ExtendWith(MockitoExtension.class)
class VideoQueueServiceTest {
    private static final Long ODA = 7L;
    private static final Long MODERATOR = 5L;
    private static final Instant SIMDI = Instant.parse("2026-12-24T10:00:00Z");

    @Mock
    private VideoQueueItemRepository videoDeposu;
    @Mock
    private RoomAccess odaErisimi;

    private final Room oda = mock(Room.class);
    private final User moderator = mock(User.class);
    private VideoQueueService servis;

    @BeforeEach
    void hazirla() {
        servis = new VideoQueueServiceImpl(videoDeposu, odaErisimi, mock(ApplicationEventPublisher.class),
                Clock.fixed(SIMDI, ZoneOffset.UTC));
        when(odaErisimi.lockRoom(ODA)).thenReturn(oda);
        when(odaErisimi.requireMember(ODA, MODERATOR))
                .thenReturn(new RoomMembership(oda, moderator, RoomRole.MODERATOR, SIMDI));
        when(videoDeposu.countByRoomId(ODA)).thenReturn(3);
    }

    @Test
    void insertingAtFirstPosition_shiftsAllDown() {
        when(oda.getType()).thenReturn(RoomType.WATCH);

        servis.create(ODA, yeniVideo(1), MODERATOR);

        verify(videoDeposu).shiftPositions(ODA, 1, 3, 1);
        verify(oda).touch(SIMDI);
    }

    @Test
    void insertingPastTheEnd_isRejected() {
        when(oda.getType()).thenReturn(RoomType.WATCH);

        assertThatThrownBy(() -> servis.create(ODA, yeniVideo(5), MODERATOR))
                .isInstanceOf(InvalidRequestException.class);
        verify(videoDeposu, never()).shiftPositions(anyLong(), anyInt(), anyInt(), anyInt());
        verify(videoDeposu, never()).save(any());
        verify(oda, never()).touch(any());
    }

    @Test
    void movingLastToFirst_shiftsTheOthersDown() {
        when(oda.getId()).thenReturn(ODA);
        when(moderator.getId()).thenReturn(MODERATOR);
        VideoQueueItem video = new VideoQueueItem("dQw4w9WgXcQ", "Üçüncü", 3, oda, moderator, SIMDI.minusSeconds(60));
        when(videoDeposu.findById(30L)).thenReturn(Optional.of(video));
        when(videoDeposu.update(video)).thenReturn(video);

        servis.patch(ODA, 30L, new VideoPatchRequest(null, null, null, 1), MODERATOR);

        verify(videoDeposu).shiftPositions(ODA, 1, 2, 1);
        assertThat(video.getPosition()).isEqualTo(1);
        verify(oda).touch(SIMDI);
    }

    private static VideoCreateRequest yeniVideo(int sira) {
        return new VideoCreateRequest("dQw4w9WgXcQ", "Yeni video", sira);
    }
}
