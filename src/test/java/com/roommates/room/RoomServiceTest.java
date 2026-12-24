package com.roommates.room;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;

import com.roommates.room.dto.RoomPatchRequest;
import com.roommates.user.User;
import com.roommates.user.UserRepository;

class RoomServiceTest {
    // Sistem saatinden uzakta: yanlış saat kullanılırsa test düşer.
    private static final Instant SIMDI = Instant.parse("2001-01-01T12:00:00Z");

    /** Hangi kodun açık sayılacağı enjekte edilen saate göre belirlenir. */
    @Test
    void makingRoomPublic_revokesCodesOpenAtTheInjectedTime() {
        RoomAccess odaErisimi = mock(RoomAccess.class);
        RoomRepository odaDeposu = mock(RoomRepository.class);
        RoomInviteRepository davetDeposu = mock(RoomInviteRepository.class);
        Room oda = mock(Room.class);
        when(oda.getId()).thenReturn(1L);
        when(oda.getVisibility()).thenReturn(RoomVisibility.PRIVATE);
        when(oda.getOwner()).thenReturn(mock(User.class));
        when(odaErisimi.lockRoom(1L)).thenReturn(oda);
        when(odaErisimi.requireOwner(1L, 2L)).thenReturn(mock(RoomMembership.class));
        when(odaDeposu.update(oda)).thenReturn(oda);
        RoomService odaServisi = new RoomServiceImpl(odaDeposu, mock(RoomMembershipRepository.class),
                davetDeposu, mock(UserRepository.class), odaErisimi, mock(RoomDeletionService.class),
                Clock.fixed(SIMDI, ZoneOffset.UTC));

        odaServisi.patch(1L, new RoomPatchRequest(null, null, null, null, RoomVisibility.PUBLIC, null), 2L);

        verify(davetDeposu).revokeOpenByRoomId(1L, SIMDI);
    }
}
