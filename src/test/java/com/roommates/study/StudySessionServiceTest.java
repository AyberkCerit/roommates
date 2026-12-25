package com.roommates.study;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.context.ApplicationEventPublisher;

import com.roommates.room.Room;
import com.roommates.room.RoomAccess;
import com.roommates.room.RoomRepository;
import com.roommates.room.RoomType;
import com.roommates.room.RoomVisibility;
import com.roommates.study.dto.StudySessionCreateRequest;
import com.roommates.study.dto.StudySessionPatchRequest;
import com.roommates.study.dto.StudySessionResponse;
import com.roommates.user.User;

/** Etkinlik ve başlangıç zamanı sistem saatinden değil enjekte edilen saatten gelir. */
class StudySessionServiceTest {
    // Sistem saatinden uzakta: yanlış saat kullanılırsa testler düşer.
    private static final Instant SIMDI = Instant.parse("2001-01-01T12:00:00Z");
    private static final Instant ESKI = SIMDI.minusSeconds(3600);

    private final StudySessionRepository oturumDeposu = mock(StudySessionRepository.class);
    private final Room oda = new Room("Oda", null, RoomType.STUDY, RoomVisibility.PUBLIC, 5, mock(User.class), ESKI);
    private StudySessionService servis;

    @BeforeEach
    void hazirla() {
        RoomAccess odaErisimi = mock(RoomAccess.class);
        when(odaErisimi.lockRoom(1L)).thenReturn(oda);
        when(oturumDeposu.update(any())).thenAnswer(cagri -> cagri.getArgument(0));
        servis = new StudySessionServiceImpl(oturumDeposu, mock(StudyParticipantRepository.class),
                mock(StudyTimerRegistry.class), mock(RoomRepository.class), odaErisimi,
                mock(ApplicationEventPublisher.class), Clock.fixed(SIMDI, ZoneOffset.UTC), 25, 5);
    }

    @Test
    void create_usesDefaultMinutesAndTouchesTheRoom() {
        StudySessionResponse yeni = servis.create(new StudySessionCreateRequest("Oturum", 1L, null, null, 4), 2L);

        assertThat(yeni.focusMinutes()).isEqualTo(25);
        assertThat(yeni.breakMinutes()).isEqualTo(5);
        assertThat(oda.getLastActivityAt()).isEqualTo(SIMDI);
    }

    @Test
    void start_writesTheSameInstantToSessionAndRoom() {
        StudySession oturum = new StudySession("Oturum", 25, 5, 4, oda);
        when(oturumDeposu.findRoomId(3L)).thenReturn(Optional.of(1L));
        when(oturumDeposu.findById(3L)).thenReturn(Optional.of(oturum));

        servis.patch(3L, new StudySessionPatchRequest(null, null, null, null, null, null,
                StudySessionStatus.RUNNING), 2L);

        assertThat(oturum.getStartedAt()).isEqualTo(SIMDI);
        assertThat(oda.getLastActivityAt()).isEqualTo(SIMDI);
    }
}
