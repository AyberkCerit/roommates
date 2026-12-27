package com.roommates.message;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

import com.roommates.common.error.ForbiddenOperationException;
import com.roommates.common.error.ResourceNotFoundException;
import com.roommates.message.dto.MessagePatchRequest;
import com.roommates.room.Room;
import com.roommates.room.RoomAccess;
import com.roommates.user.User;

/** Mesajı yalnız yazarı düzenler; başkasınınkini yalnız moderatör siler; başka odanın mesajı yoktur. */
class MessageServiceTest {
    private static final long ODA = 1L;
    private static final long YAZAR = 2L;
    private static final long BASKASI = 3L;
    private static final long MESAJ = 10L;

    private final MessageRepository mesajDeposu = mock(MessageRepository.class);
    private final RoomAccess odaErisimi = mock(RoomAccess.class);
    private final Room oda = mock(Room.class);
    private final Message mesaj = mock(Message.class);
    private final MessageService servis = new MessageServiceImpl(mesajDeposu, odaErisimi,
            mock(ApplicationEventPublisher.class), Clock.systemUTC());

    @BeforeEach
    void hazirla() {
        User yazar = mock(User.class);
        when(yazar.getId()).thenReturn(YAZAR);
        when(oda.getId()).thenReturn(ODA);
        when(mesaj.getRoom()).thenReturn(oda);
        when(mesaj.getAuthor()).thenReturn(yazar);
        when(odaErisimi.lockRoom(ODA)).thenReturn(oda);
        when(mesajDeposu.findById(MESAJ)).thenReturn(Optional.of(mesaj));
    }

    @Test
    void edit_byAnyoneButTheAuthor_isForbidden() {
        assertThatThrownBy(() -> servis.patch(ODA, MESAJ, new MessagePatchRequest(null, "yeni"), BASKASI))
                .isInstanceOf(ForbiddenOperationException.class);
    }

    @Test
    void delete_ofSomeoneElsesMessage_needsModerator() {
        doThrow(new ForbiddenOperationException("yetki yok")).when(odaErisimi).requireModerator(ODA, BASKASI);

        assertThatThrownBy(() -> servis.delete(ODA, MESAJ, BASKASI)).isInstanceOf(ForbiddenOperationException.class);
        verify(mesajDeposu, never()).delete(mesaj);

        servis.delete(ODA, MESAJ, YAZAR);

        verify(mesajDeposu).delete(mesaj);
        verify(odaErisimi, never()).requireModerator(ODA, YAZAR);
    }

    @Test
    void messageOfAnotherRoom_isNotFound() {
        when(oda.getId()).thenReturn(99L);

        assertThatThrownBy(() -> servis.delete(ODA, MESAJ, YAZAR)).isInstanceOf(ResourceNotFoundException.class);
        verify(mesajDeposu, never()).delete(mesaj);
    }
}
