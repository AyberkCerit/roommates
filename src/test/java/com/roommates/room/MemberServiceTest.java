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

import org.springframework.context.ApplicationEventPublisher;

import com.roommates.common.error.InvalidRequestException;
import com.roommates.user.User;
import com.roommates.user.UserRepository;

/** Katılmada kodun süresi sistem saatine değil enjekte edilen saate göre belirlenir. */
class MemberServiceTest {
    // Sistem saatinden uzakta: karşılaştırma yanlış saatle yapılırsa testler düşer.
    private static final Instant SIMDI = Instant.parse("2001-01-01T12:00:00Z");
    private static final String KOD = "AAAAAAAAAAAAAAAAAAAAAA";

    private final Room oda = mock(Room.class);
    private final RoomInviteRepository davetDeposu = mock(RoomInviteRepository.class);
    private MemberService uyeServisi;

    @BeforeEach
    void hazirla() {
        RoomAccess odaErisimi = mock(RoomAccess.class);
        RoomMembershipRepository uyelikDeposu = mock(RoomMembershipRepository.class);
        UserRepository kullaniciDeposu = mock(UserRepository.class);
        when(odaErisimi.lockRoom(1L)).thenReturn(oda);
        when(oda.getId()).thenReturn(1L);
        when(oda.getVisibility()).thenReturn(RoomVisibility.PRIVATE);
        when(oda.getMaxMembers()).thenReturn(5);
        when(uyelikDeposu.save(any())).thenAnswer(cagri -> cagri.getArgument(0));
        when(kullaniciDeposu.findById(2L)).thenReturn(Optional.of(mock(User.class)));
        uyeServisi = new MemberServiceImpl(uyelikDeposu, mock(RoomBanRepository.class), davetDeposu,
                kullaniciDeposu, odaErisimi, mock(ApplicationEventPublisher.class),
                Clock.fixed(SIMDI, ZoneOffset.UTC), mock(OnlineMembers.class));
    }

    @Test
    void join_justBeforeExpiry() {
        kodunSuresi(SIMDI.plusNanos(1000));

        assertThat(uyeServisi.join(1L, 2L, KOD).created()).isTrue();
    }

    @Test
    void join_atExpiry() {
        kodunSuresi(SIMDI);

        assertThatThrownBy(() -> uyeServisi.join(1L, 2L, KOD)).isInstanceOf(InvalidRequestException.class);
    }

    private void kodunSuresi(Instant sonKullanma) {
        when(davetDeposu.findByRoomIdAndCode(1L, KOD))
                .thenReturn(Optional.of(new RoomInvite(oda, null, KOD, sonKullanma, SIMDI.minusSeconds(60))));
    }
}
