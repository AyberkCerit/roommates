package com.roommates.playback;

import java.security.Principal;

import org.springframework.messaging.handler.annotation.DestinationVariable;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.stereotype.Controller;

import com.roommates.playback.dto.PlaybackCommand;

/** Oynatma komutları; hata yalnız komutu gönderen bağlantının {@code /user/queue/errors} kuyruğuna gider. */
@Controller
public class PlaybackMessageController {
    private final PlaybackService oynatmaServisi;

    public PlaybackMessageController(PlaybackService oynatmaServisi) {
        this.oynatmaServisi = oynatmaServisi;
    }

    @MessageMapping("/rooms/{roomId}/playback")
    public void command(@DestinationVariable Long roomId, @Payload PlaybackCommand komut, Principal kimlik) {
        oynatmaServisi.execute(roomId, komut, Long.valueOf(kimlik.getName()));
    }
}
