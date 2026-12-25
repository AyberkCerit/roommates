package com.roommates.message;

import java.net.URI;

import jakarta.validation.Valid;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import com.roommates.common.error.ErrorResponse;
import com.roommates.common.security.CurrentUser;
import com.roommates.common.web.PageQuery;
import com.roommates.common.web.PageResponse;
import com.roommates.message.dto.MessageCreateRequest;
import com.roommates.message.dto.MessagePatchRequest;
import com.roommates.message.dto.MessageResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@RestController
@RequestMapping("/api/rooms/{roomId}/messages")
@Tag(name = "Sohbet", description = "Odanın metin mesajları")
public class MessageController {
    private final MessageService mesajServisi;

    public MessageController(MessageService mesajServisi) {
        this.mesajServisi = mesajServisi;
    }

    @GetMapping
    @Operation(summary = "Mesajları sayfalı listele, en yeni önce (yalnız oda üyeleri)")
    @ApiResponse(responseCode = "200", description = "Sayfa döndü")
    @ApiResponse(responseCode = "400", description = "Geçersiz sayfa değeri",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "401", description = "Giriş yapılmamış",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "403", description = "Yetki yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Oda yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    public PageResponse<MessageResponse> mesajlariListele(
            @PathVariable Long roomId,
            @Parameter(description = "Sayfa numarası, 0'dan başlar")
            @RequestParam(defaultValue = PageQuery.DEFAULT_PAGE) int page,
            @Parameter(description = "Sayfadaki kayıt sayısı, 1-100")
            @RequestParam(defaultValue = PageQuery.DEFAULT_SIZE) int size,
            Authentication girisYapan) {
        return mesajServisi.findAll(roomId, CurrentUser.id(girisYapan), new PageQuery(page, size, null));
    }

    @GetMapping("/{messageId}")
    @Operation(summary = "Tek mesajı getir (yalnız oda üyeleri)")
    @ApiResponse(responseCode = "200", description = "Mesaj bulundu")
    @ApiResponse(responseCode = "400", description = "Geçersiz numara",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "401", description = "Giriş yapılmamış",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "403", description = "Yetki yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Oda veya mesaj yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    public MessageResponse mesajGetir(@PathVariable Long roomId, @PathVariable Long messageId,
                                      Authentication girisYapan) {
        return mesajServisi.findById(roomId, messageId, CurrentUser.id(girisYapan));
    }

    @PostMapping
    @Operation(summary = "Odaya mesaj yaz (yalnız oda üyeleri; 1-1000 karakter)")
    @ApiResponse(responseCode = "201", description = "Mesaj yazıldı")
    @ApiResponse(responseCode = "400", description = "Geçersiz istek",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "401", description = "Giriş yapılmamış",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "403", description = "Yetki yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Oda yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "409", description = "Kayıt aynı anda değişiyor",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    public ResponseEntity<MessageResponse> mesajYaz(@PathVariable Long roomId,
                                                    @Valid @RequestBody MessageCreateRequest istek,
                                                    Authentication girisYapan) {
        MessageResponse yeniMesaj = mesajServisi.create(roomId, istek, CurrentUser.id(girisYapan));

        URI adres = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(yeniMesaj.id())
                .toUri();

        return ResponseEntity.created(adres).body(yeniMesaj);
    }

    @PatchMapping("/{messageId}")
    @Operation(summary = "Mesajı düzenle (yalnız yazarı)")
    @ApiResponse(responseCode = "200", description = "Güncellendi")
    @ApiResponse(responseCode = "400", description = "Geçersiz istek veya gövdede id var",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "401", description = "Giriş yapılmamış",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "403", description = "Yetki yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Oda veya mesaj yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "409", description = "Kayıt aynı anda değişiyor",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    public MessageResponse mesajDuzenle(@PathVariable Long roomId, @PathVariable Long messageId,
                                        @Valid @RequestBody MessagePatchRequest istek,
                                        Authentication girisYapan) {
        return mesajServisi.patch(roomId, messageId, istek, CurrentUser.id(girisYapan));
    }

    @DeleteMapping("/{messageId}")
    @Operation(summary = "Mesajı sil (yazarı, oda sahibi veya moderatör)")
    @ApiResponse(responseCode = "204", description = "Silindi")
    @ApiResponse(responseCode = "400", description = "Geçersiz numara",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "401", description = "Giriş yapılmamış",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "403", description = "Yetki yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Oda veya mesaj yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "409", description = "Kayıt aynı anda değişiyor",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    public ResponseEntity<Void> mesajSil(@PathVariable Long roomId, @PathVariable Long messageId,
                                         Authentication girisYapan) {
        mesajServisi.delete(roomId, messageId, CurrentUser.id(girisYapan));
        return ResponseEntity.noContent().build();
    }
}
