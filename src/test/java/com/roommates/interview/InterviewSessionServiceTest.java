package com.roommates.interview;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import org.springframework.context.ApplicationEventPublisher;

import com.roommates.interview.dto.InterviewSessionCreateRequest;
import com.roommates.interview.dto.InterviewSessionPatchRequest;
import com.roommates.room.Room;
import com.roommates.room.RoomAccess;
import com.roommates.room.RoomMembership;
import com.roommates.room.RoomMembershipRepository;
import com.roommates.room.RoomRole;
import com.roommates.room.RoomType;
import com.roommates.user.User;
import com.roommates.user.UserRepository;

class InterviewSessionServiceTest {
    // Sistem saatinden uzakta: yanlış saat kullanılırsa testler düşer.
    private static final Instant SIMDI = Instant.parse("2001-01-01T12:00:00Z");
    private static final Long ODA = 1L;

    private final InterviewSessionRepository mulakatDeposu = mock(InterviewSessionRepository.class);
    private final RoomMembershipRepository uyelikDeposu = mock(RoomMembershipRepository.class);
    private final Room oda = mock(Room.class);
    private InterviewSessionService servis;
    private User mulakatci;
    private User aday;

    @BeforeEach
    void hazirla() {
        RoomAccess odaErisimi = mock(RoomAccess.class);
        when(odaErisimi.lockRoom(ODA)).thenReturn(oda);
        when(oda.getId()).thenReturn(ODA);
        when(oda.getType()).thenReturn(RoomType.INTERVIEW);
        when(mulakatDeposu.update(any())).thenAnswer(cagri -> cagri.getArgument(0));
        mulakatci = uye(2L);
        aday = uye(3L);
        servis = new InterviewSessionServiceImpl(mulakatDeposu, uyelikDeposu, mock(UserRepository.class),
                odaErisimi, new ParticipantAccess(mulakatDeposu, odaErisimi), mock(ApplicationEventPublisher.class), Clock.fixed(SIMDI, ZoneOffset.UTC),
                (konu, haric) -> "teknik: " + konu, (konu, haric) -> "davranışsal: " + konu);
    }

    @ParameterizedTest
    @CsvSource({"TECHNICAL, teknik: Java", "BEHAVIORAL, davranışsal: Java"})
    void create_takesTheQuestionFromTheProviderOfTheCategory(InterviewCategory kategori, String soru) {
        InterviewSessionCreateRequest istek = new InterviewSessionCreateRequest(ODA, 2L, 3L, "Java", kategori, SIMDI);

        assertThat(servis.create(istek, 2L).questionRound1()).isEqualTo(soru);
    }

    /** Etkinlik zamanı sistem saatinden değil enjekte edilen saatten gelir. */
    @Test
    void statusChange_touchesTheRoomAtTheInjectedTime() {
        InterviewSession mulakat = new InterviewSession("Java", InterviewCategory.TECHNICAL, "Soru?",
                InterviewStatus.SCHEDULED, SIMDI, oda, mulakatci, aday);
        when(mulakatDeposu.findRoomId(4L)).thenReturn(Optional.of(ODA));
        when(mulakatDeposu.findById(4L)).thenReturn(Optional.of(mulakat));

        servis.patch(4L, new InterviewSessionPatchRequest(null, null, null, null, null, null, null,
                InterviewStatus.ROUND_1, null), 2L);

        verify(oda).touch(SIMDI);
    }

    private User uye(Long id) {
        User kisi = mock(User.class);
        when(kisi.getId()).thenReturn(id);
        when(uyelikDeposu.findByRoomIdAndUserId(ODA, id))
                .thenReturn(Optional.of(new RoomMembership(oda, kisi, RoomRole.MEMBER, SIMDI)));
        return kisi;
    }
}
