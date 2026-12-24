package com.roommates.room;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.roommates.common.error.InvalidRequestException;
import com.roommates.room.dto.InviteCreateRequest;
import com.roommates.user.User;
import com.roommates.user.UserRepository;

/** Süre sınırı sistem saatine değil enjekte edilen saate göre belirlenir. */
class InviteServiceTest {
    // Sistem saatinden uzakta: karşılaştırma yanlış saatle yapılırsa testler düşer.
    private static final Instant SIMDI = Instant.parse("2001-01-01T12:00:00Z");

    private InviteService davetServisi;

    @BeforeEach
    void hazirla() {
        RoomInviteRepository davetDeposu = mock(RoomInviteRepository.class);
        UserRepository kullaniciDeposu = mock(UserRepository.class);
        Room oda = new Room("Oda", null, RoomType.WATCH, RoomVisibility.PRIVATE, 5, mock(User.class), SIMDI);
        RoomAccess odaErisimi = mock(RoomAccess.class);
        when(odaErisimi.lockRoom(1L)).thenReturn(oda);
        when(kullaniciDeposu.findById(2L)).thenReturn(Optional.of(mock(User.class)));
        when(davetDeposu.save(any())).thenAnswer(cagri -> cagri.getArgument(0));
        davetServisi = new InviteServiceImpl(davetDeposu, kullaniciDeposu, odaErisimi,
                Clock.fixed(SIMDI, ZoneOffset.UTC));
    }

    @Test
    void create_expiryMustBeAfterNow() {
        for (Instant an : new Instant[] {SIMDI, SIMDI.minusSeconds(1), SIMDI.plusNanos(999)}) {
            assertThatThrownBy(() -> davetServisi.create(1L, 2L, new InviteCreateRequest(an)))
                    .as("%s", an).isInstanceOf(InvalidRequestException.class);
        }
    }

    @Test
    void create_expiryJustAfterNowIsAccepted() {
        Instant an = SIMDI.plusNanos(1000);

        assertThat(davetServisi.create(1L, 2L, new InviteCreateRequest(an)).expiresAt()).isEqualTo(an);
    }
}
