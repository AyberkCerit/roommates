package com.roommates.video;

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

import com.roommates.common.error.InvalidRequestException;
import com.roommates.room.Room;
import com.roommates.room.RoomRepository;
import com.roommates.room.RoomType;
import com.roommates.user.User;
import com.roommates.user.UserRepository;
import com.roommates.video.dto.VideoCreateRequest;
import com.roommates.video.dto.VideoPatchRequest;

/** Kuyrukta 3 video varken sıra kaydırma kuralları. */
@ExtendWith(MockitoExtension.class)
class VideoQueueServiceTest {
    private static final Long ODA = 7L;
    private static final Long EKLEYEN = 5L;
    private static final Instant SIMDI = Instant.parse("2026-12-24T10:00:00Z");

    @Mock
    private VideoQueueItemRepository videoDeposu;
    @Mock
    private RoomRepository odaDeposu;
    @Mock
    private UserRepository kullaniciDeposu;

    private final Room oda = mock(Room.class);
    private final User ekleyen = mock(User.class);
    private VideoQueueService servis;

    @BeforeEach
    void hazirla() {
        servis = new VideoQueueServiceImpl(videoDeposu, odaDeposu, kullaniciDeposu,
                Clock.fixed(SIMDI, ZoneOffset.UTC));
        when(odaDeposu.findById(ODA)).thenReturn(Optional.of(oda));
        when(videoDeposu.countByRoomId(ODA)).thenReturn(3);
    }

    @Test
    void insertingAtFirstPosition_shiftsAllDown() {
        izlemeOdasi();

        servis.create(ODA, yeniVideo(1), EKLEYEN);

        verify(videoDeposu).shiftPositions(ODA, 1, 3, 1);
    }

    @Test
    void insertingPastTheEnd_isRejected() {
        izlemeOdasi();

        assertThatThrownBy(() -> servis.create(ODA, yeniVideo(5), EKLEYEN))
                .isInstanceOf(InvalidRequestException.class);
        verify(videoDeposu, never()).shiftPositions(anyLong(), anyInt(), anyInt(), anyInt());
        verify(videoDeposu, never()).save(any());
    }

    @Test
    void movingLastToFirst_shiftsTheOthersDown() {
        when(oda.getId()).thenReturn(ODA);
        VideoQueueItem video = new VideoQueueItem("dQw4w9WgXcQ", "Üçüncü", 3, oda, ekleyen, SIMDI);
        when(videoDeposu.findById(30L)).thenReturn(Optional.of(video));
        when(videoDeposu.update(video)).thenReturn(video);

        servis.patch(ODA, 30L, new VideoPatchRequest(null, null, null, 1));

        verify(videoDeposu).shiftPositions(ODA, 1, 2, 1);
    }

    private void izlemeOdasi() {
        when(oda.getType()).thenReturn(RoomType.WATCH);
        when(kullaniciDeposu.findById(EKLEYEN)).thenReturn(Optional.of(ekleyen));
    }

    private static VideoCreateRequest yeniVideo(int sira) {
        return new VideoCreateRequest("dQw4w9WgXcQ", "Yeni video", sira);
    }
}
