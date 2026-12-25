package com.roommates.message.dto;

import java.time.Instant;

import com.roommates.message.Message;
import com.roommates.user.User;

public record MessageResponse(
        Long id,
        Long authorId,
        String authorName,
        String content,
        Instant sentAt,
        Instant editedAt
) {
    private static final String SILINMIS_YAZAR = "Silinmiş kullanıcı";

    public static MessageResponse from(Message mesaj) {
        User yazar = mesaj.getAuthor();
        Long yazarId = null;
        String yazarAdi = SILINMIS_YAZAR;
        if (yazar != null) {
            yazarId = yazar.getId();
            yazarAdi = yazar.getDisplayName();
        }
        return new MessageResponse(mesaj.getId(), yazarId, yazarAdi, mesaj.getContent(), mesaj.getSentAt(),
                mesaj.getEditedAt());
    }

    /** İçerik günlüğe yazılmaz; Spring cevap ve istek nesnelerini ayrıntılı düzeyde yazar. */
    @Override
    public String toString() {
        return "MessageResponse[id=" + id + "]";
    }
}
