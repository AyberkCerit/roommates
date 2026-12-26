package com.roommates.playback;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.roommates.common.error.ErrorResponse;
import com.roommates.common.security.CurrentUser;
import com.roommates.playback.dto.PlaybackResponse;

/** Okuma REST'ten, komutlar WebSocket'ten ({@link PlaybackMessageController}). */
@RestController
@RequestMapping("/api/rooms/{roomId}/playback")
@Tag(name = "Ortak oynatma")
public class PlaybackController {
    private final PlaybackService oynatmaServisi;

    public PlaybackController(PlaybackService oynatmaServisi) {
        this.oynatmaServisi = oynatmaServisi;
    }

    @GetMapping
    @Operation(summary = "İzleme odasının oynatma durumunu getir (yalnız oda üyeleri)",
            description = "positionSeconds, measuredAt anındaki konumdur. Oynuyorsa istemci buna "
                    + "serverTime - measuredAt (negatifse 0) ile cevabı aldığından beri geçen süreyi ekler. "
                    + "Hiç video yüklenmediyse videoId null, playing false, konum 0 döner. Komutlar WebSocket ile "
                    + "/app/rooms/{roomId}/playback adresine gönderilir.")
    @ApiResponse(responseCode = "200", description = "Durum döndü")
    @ApiResponse(responseCode = "400", description = "Geçersiz numara ya da oda izleme odası değil",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "401", description = "Giriş yapılmamış",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "403", description = "Yetki yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Oda yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    public PlaybackResponse oynatmaDurumu(@PathVariable Long roomId, Authentication girisYapan) {
        return oynatmaServisi.state(roomId, CurrentUser.id(girisYapan));
    }
}
