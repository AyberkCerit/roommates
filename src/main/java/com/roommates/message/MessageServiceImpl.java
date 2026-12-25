package com.roommates.message;

import java.time.Clock;
import java.time.Instant;
import java.util.List;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.roommates.common.error.ForbiddenOperationException;
import com.roommates.common.error.InvalidRequestException;
import com.roommates.common.error.ResourceNotFoundException;
import com.roommates.common.event.RoomEvent;
import com.roommates.common.event.RoomEventType;
import com.roommates.common.web.PageQuery;
import com.roommates.common.web.PageResponse;
import com.roommates.message.dto.MessageCreateRequest;
import com.roommates.message.dto.MessagePatchRequest;
import com.roommates.message.dto.MessageResponse;
import com.roommates.room.Room;
import com.roommates.room.RoomAccess;
import com.roommates.room.RoomMembership;

/** Mesaj yazan, düzenleyen ve silen her işlem önce odayı kilitler; üyelik ve mesaj kilitten sonra okunur. */
@Service
public class MessageServiceImpl implements MessageService {
    private final MessageRepository mesajDeposu;
    private final RoomAccess odaErisimi;
    private final ApplicationEventPublisher olayYayinci;
    private final Clock saat;

    public MessageServiceImpl(MessageRepository mesajDeposu,
                              RoomAccess odaErisimi,
                              ApplicationEventPublisher olayYayinci,
                              Clock saat) {
        this.mesajDeposu = mesajDeposu;
        this.odaErisimi = odaErisimi;
        this.olayYayinci = olayYayinci;
        this.saat = saat;
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<MessageResponse> findAll(Long roomId, Long userId, PageQuery sayfa) {
        odaErisimi.requireMember(roomId, userId);

        List<MessageResponse> mesajlar = mesajDeposu.findPageByRoomId(roomId, sayfa).stream()
                .map(MessageResponse::from)
                .toList();
        return PageResponse.of(mesajlar, sayfa, mesajDeposu.countByRoomId(roomId));
    }

    @Override
    @Transactional(readOnly = true)
    public MessageResponse findById(Long roomId, Long messageId, Long userId) {
        odaErisimi.requireMember(roomId, userId);
        return MessageResponse.from(mesajiBul(roomId, messageId));
    }

    @Override
    @Transactional
    public MessageResponse create(Long roomId, MessageCreateRequest istek, Long userId) {
        Room oda = odaErisimi.lockRoom(roomId);
        RoomMembership uyelik = odaErisimi.requireMember(roomId, userId);

        Instant simdi = Instant.now(saat);
        Message yeniMesaj = mesajDeposu.save(new Message(oda, uyelik.getUser(), istek.content(), simdi));
        oda.touch(simdi);

        MessageResponse cevap = MessageResponse.from(yeniMesaj);
        yayinla(RoomEventType.MESSAGE_CREATED, roomId, cevap);
        return cevap;
    }

    @Override
    @Transactional
    public MessageResponse patch(Long roomId, Long messageId, MessagePatchRequest istek, Long userId) {
        Room oda = odaErisimi.lockRoom(roomId);
        odaErisimi.requireMember(roomId, userId);
        Message mesaj = mesajiBul(roomId, messageId);
        if (!yazariMi(mesaj, userId)) {
            throw new ForbiddenOperationException("Mesajı yalnız yazarı düzenleyebilir");
        }
        if (istek.id() != null) {
            throw new InvalidRequestException("Birincil anahtar (id) PATCH ile değiştirilemez");
        }

        Instant simdi = Instant.now(saat);
        mesaj.edit(istek.content(), simdi);
        oda.touch(simdi);

        MessageResponse cevap = MessageResponse.from(mesaj);
        yayinla(RoomEventType.MESSAGE_UPDATED, roomId, cevap);
        return cevap;
    }

    @Override
    @Transactional
    public void delete(Long roomId, Long messageId, Long userId) {
        odaErisimi.lockRoom(roomId);
        odaErisimi.requireMember(roomId, userId);
        Message mesaj = mesajiBul(roomId, messageId);
        if (!yazariMi(mesaj, userId)) {
            odaErisimi.requireModerator(roomId, userId);
        }

        mesajDeposu.delete(mesaj);
        yayinla(RoomEventType.MESSAGE_DELETED, roomId, messageId);
    }

    private boolean yazariMi(Message mesaj, Long userId) {
        return mesaj.getAuthor() != null && mesaj.getAuthor().getId().equals(userId);
    }

    private Message mesajiBul(Long roomId, Long messageId) {
        return mesajDeposu.findById(messageId)
                .filter(mesaj -> mesaj.getRoom().getId().equals(roomId))
                .orElseThrow(() -> new ResourceNotFoundException("Mesaj", messageId));
    }

    private void yayinla(RoomEventType tur, Long roomId, Object govde) {
        olayYayinci.publishEvent(new RoomEvent(tur, roomId, Instant.now(saat), govde));
    }
}
