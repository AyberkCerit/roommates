package com.roommates.room;

import java.net.URI;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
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
import com.roommates.room.dto.InviteCreateRequest;
import com.roommates.room.dto.InviteResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@RestController
@RequestMapping("/api/rooms/{roomId}/invites")
@Tag(name = "Davet kodları", description = "Özel odalar için davet kodu üretme, listeleme ve iptal")
public class InviteController {
    private final InviteService davetServisi;

    public InviteController(InviteService davetServisi) {
        this.davetServisi = davetServisi;
    }

    @PostMapping
    @Operation(summary = "Davet kodu üret (sahip veya moderatör; gövde ve expiresAt isteğe bağlı)")
    @ApiResponse(responseCode = "201", description = "Kod üretildi")
    @ApiResponse(responseCode = "400", description = "Açık oda, geçmiş expiresAt veya okunamayan gövde",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "401", description = "Giriş yapılmamış",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "403", description = "Yetki yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Oda yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "409", description = "Kayıt aynı anda değişiyor",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    public ResponseEntity<InviteResponse> davetOlustur(@PathVariable Long roomId,
                                                       @RequestBody(required = false) InviteCreateRequest istek,
                                                       Authentication girisYapan) {
        InviteResponse davet = davetServisi.create(roomId, CurrentUser.id(girisYapan), istek);

        URI adres = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{inviteId}")
                .buildAndExpand(davet.id())
                .toUri();
        return ResponseEntity.created(adres).body(davet);
    }

    @GetMapping
    @Operation(summary = "Davet kodlarını sayfalı listele, en yeni önce (sahip veya moderatör)")
    @ApiResponse(responseCode = "200", description = "Sayfa döndü")
    @ApiResponse(responseCode = "400", description = "Geçersiz sayfa değeri",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "401", description = "Giriş yapılmamış",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "403", description = "Yetki yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Oda yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    public PageResponse<InviteResponse> davetleriListele(
            @PathVariable Long roomId,
            @Parameter(description = "Sayfa numarası, 0'dan başlar")
            @RequestParam(defaultValue = PageQuery.DEFAULT_PAGE) int page,
            @Parameter(description = "Sayfadaki kayıt sayısı, 1-100")
            @RequestParam(defaultValue = PageQuery.DEFAULT_SIZE) int size,
            Authentication girisYapan) {
        return davetServisi.findAll(roomId, CurrentUser.id(girisYapan), new PageQuery(page, size, null));
    }

    @GetMapping("/{inviteId}")
    @Operation(summary = "Davet kodunu numarasıyla getir (sahip veya moderatör)")
    @ApiResponse(responseCode = "200", description = "Davet bulundu")
    @ApiResponse(responseCode = "400", description = "Geçersiz numara",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "401", description = "Giriş yapılmamış",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "403", description = "Yetki yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Oda veya davet yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    public InviteResponse davetGetir(@PathVariable Long roomId, @PathVariable Long inviteId,
                                     Authentication girisYapan) {
        return davetServisi.findById(roomId, inviteId, CurrentUser.id(girisYapan));
    }

    @DeleteMapping("/{inviteId}")
    @Operation(summary = "Davet kodunu iptal et (sahip veya moderatör); kayıt kalır")
    @ApiResponse(responseCode = "204", description = "İptal edildi veya zaten iptaldi")
    @ApiResponse(responseCode = "401", description = "Giriş yapılmamış",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "403", description = "Yetki yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Oda veya davet yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "400", description = "Geçersiz numara",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "409", description = "Kayıt aynı anda değişiyor",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    public ResponseEntity<Void> davetIptalEt(@PathVariable Long roomId, @PathVariable Long inviteId,
                                             Authentication girisYapan) {
        davetServisi.revoke(roomId, inviteId, CurrentUser.id(girisYapan));
        return ResponseEntity.noContent().build();
    }
}
