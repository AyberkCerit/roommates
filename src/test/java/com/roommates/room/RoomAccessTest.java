package com.roommates.room;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.roommates.common.error.ForbiddenOperationException;
import com.roommates.common.error.InvalidRequestException;
import com.roommates.common.error.ResourceNotFoundException;
import com.roommates.user.User;

/** SRS §3.10'daki final oda yetki matrisinin üyelik satırları; rolü boş olan sütun üye olmayan kişidir. */
class RoomAccessTest {
    private static final Long ODA = 7L;
    private static final Long KISI = 5L;
    private static final Instant AN = Instant.parse("2026-12-24T10:00:00Z");

    private final RoomRepository odaDeposu = mock(RoomRepository.class);
    private final RoomMembershipRepository uyelikDeposu = mock(RoomMembershipRepository.class);
    private final User kisi = mock(User.class);
    private final RoomAccess erisim = new RoomAccess(odaDeposu, uyelikDeposu);

    @ParameterizedTest
    @CsvSource(nullValues = "-", value = {
            "PUBLIC,  -,         true",
            "PUBLIC,  MEMBER,    true",
            "PUBLIC,  MODERATOR, true",
            "PUBLIC,  OWNER,     true",
            "PRIVATE, -,         false",
            "PRIVATE, MEMBER,    true",
            "PRIVATE, MODERATOR, true",
            "PRIVATE, OWNER,     true"})
    void requireVisible_privateRoomOnlyForMembers(RoomVisibility gorunurluk, RoomRole rol, boolean izinli) {
        Room oda = odaVar(gorunurluk);
        uyelikVar(oda, rol);

        if (izinli) {
            assertThat(erisim.requireVisible(ODA, KISI)).isSameAs(oda);
        } else {
            yasak(() -> erisim.requireVisible(ODA, KISI));
        }
    }

    @ParameterizedTest
    @CsvSource(nullValues = "-", value = {
            "-,         false, false, false",
            "MEMBER,    true,  false, false",
            "MODERATOR, true,  true,  false",
            "OWNER,     true,  true,  true"})
    void roles_openTheirOwnRowsOfTheMatrix(RoomRole rol, boolean uyeIsi, boolean moderatorIsi, boolean sahipIsi) {
        // Açık odada da üye olmayan yalnız odayı görür.
        for (RoomVisibility gorunurluk : RoomVisibility.values()) {
            RoomMembership uyelik = uyelikVar(odaVar(gorunurluk), rol);

            denetle(uyeIsi, uyelik, () -> erisim.requireMember(ODA, KISI));
            denetle(moderatorIsi, uyelik, () -> erisim.requireModerator(ODA, KISI));
            denetle(sahipIsi, uyelik, () -> erisim.requireOwner(ODA, KISI));
        }
    }

    @Test
    void missingRoom_isNotFoundForEveryCheck() {
        when(odaDeposu.findById(ODA)).thenReturn(Optional.empty());

        for (Denetim denetim : new Denetim[] {
                () -> erisim.requireVisible(ODA, KISI),
                () -> erisim.requireMember(ODA, KISI),
                () -> erisim.requireModerator(ODA, KISI),
                () -> erisim.requireOwner(ODA, KISI)}) {
            assertThatThrownBy(denetim::calistir)
                    .isInstanceOf(ResourceNotFoundException.class)
                    .hasMessage("Oda bulunamadı: id=7");
        }
    }

    @Test
    void lockRoom_readsWithTheWriteLock() {
        Room oda = new Room("Oda", null, RoomType.WATCH, RoomVisibility.PUBLIC, 4, kisi, AN);
        when(odaDeposu.findByIdForUpdate(ODA)).thenReturn(Optional.of(oda), Optional.empty());

        assertThat(erisim.lockRoom(ODA)).isSameAs(oda);
        assertThatThrownBy(() -> erisim.lockRoom(ODA))
                .isInstanceOf(ResourceNotFoundException.class)
                .hasMessage("Oda bulunamadı: id=7");
    }

    @Test
    void requireSameRoom_acceptsTheSameOrNoRoom() {
        // Aynı nesne değil: id'ler değer olarak karşılaştırılmalı.
        assertThatCode(() -> RoomAccess.requireSameRoom(1000L, Long.valueOf("1000"))).doesNotThrowAnyException();
        assertThatCode(() -> RoomAccess.requireSameRoom(1000L, null)).doesNotThrowAnyException();
        assertThatThrownBy(() -> RoomAccess.requireSameRoom(1000L, 1001L))
                .isInstanceOf(InvalidRequestException.class)
                .hasMessage("Oturum başka odaya taşınamaz");
    }

    private void denetle(boolean izinli, RoomMembership uyelik, Denetim denetim) {
        if (izinli) {
            assertThat(denetim.calistir()).isSameAs(uyelik);
        } else {
            yasak(denetim);
        }
    }

    private static void yasak(Denetim denetim) {
        assertThatThrownBy(denetim::calistir).isInstanceOf(ForbiddenOperationException.class);
    }

    private Room odaVar(RoomVisibility gorunurluk) {
        Room oda = new Room("Oda", null, RoomType.WATCH, gorunurluk, 4, kisi, AN);
        when(odaDeposu.findById(ODA)).thenReturn(Optional.of(oda));
        return oda;
    }

    private RoomMembership uyelikVar(Room oda, RoomRole rol) {
        RoomMembership uyelik = null;
        if (rol != null) {
            uyelik = new RoomMembership(oda, kisi, rol, AN);
        }
        when(uyelikDeposu.findByRoomIdAndUserId(ODA, KISI)).thenReturn(Optional.ofNullable(uyelik));
        return uyelik;
    }

    private interface Denetim {
        Object calistir();
    }
}
