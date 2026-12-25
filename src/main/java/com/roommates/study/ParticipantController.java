package com.roommates.study;

import java.net.URI;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import com.roommates.common.error.ErrorResponse;
import com.roommates.common.security.CurrentUser;
import com.roommates.study.dto.ParticipantListResponse;
import com.roommates.study.dto.ParticipantResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@RestController
@RequestMapping("/api/study-sessions/{id}/participants")
@Tag(name = "Çalışma katılımcıları", description = "Oturuma katılma, ayrılma ve ortak evre")
public class ParticipantController {
    private final ParticipantService katilimServisi;

    public ParticipantController(ParticipantService katilimServisi) {
        this.katilimServisi = katilimServisi;
    }

    @PostMapping
    @Operation(summary = "Oturuma katıl (yalnız oda üyeleri; başka oturumdaysa ondan ayrılır)")
    @ApiResponse(responseCode = "201", description = "Katıldı")
    @ApiResponse(responseCode = "200", description = "Zaten bu oturumdaydı")
    @ApiResponse(responseCode = "400", description = "Geçersiz numara veya biten oturum",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "401", description = "Giriş yapılmamış",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "403", description = "Yetki yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Oturum yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "409", description = "Aynı anda başka bir oturuma katıldı; yeniden deneyin",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    public ResponseEntity<ParticipantResponse> oturumaKatil(@PathVariable Long id, Authentication girisYapan) {
        ParticipantService.JoinResult sonuc = katilimServisi.join(id, CurrentUser.id(girisYapan));
        if (!sonuc.created()) {
            return ResponseEntity.ok(sonuc.participant());
        }

        URI adres = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{userId}")
                .buildAndExpand(sonuc.participant().userId())
                .toUri();

        return ResponseEntity.created(adres).body(sonuc.participant());
    }

    @GetMapping
    @Operation(summary = "Katılımcıları ve çalışan oturumun evresini getir (yalnız oda üyeleri)")
    @ApiResponse(responseCode = "200", description = "Liste döndü")
    @ApiResponse(responseCode = "400", description = "Geçersiz numara",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "401", description = "Giriş yapılmamış",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "403", description = "Yetki yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Oturum yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    public ParticipantListResponse katilimcilariListele(@PathVariable Long id, Authentication girisYapan) {
        return katilimServisi.findAll(id, CurrentUser.id(girisYapan));
    }

    @GetMapping("/{userId}")
    @Operation(summary = "Tek katılımcıyı getir (yalnız oda üyeleri)")
    @ApiResponse(responseCode = "200", description = "Katılımcı bulundu")
    @ApiResponse(responseCode = "400", description = "Geçersiz numara",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "401", description = "Giriş yapılmamış",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "403", description = "Yetki yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Oturum veya katılımcı yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    public ParticipantResponse katilimciGetir(@PathVariable Long id, @PathVariable Long userId,
                                              Authentication girisYapan) {
        return katilimServisi.find(id, userId, CurrentUser.id(girisYapan));
    }

    @DeleteMapping("/{userId}")
    @Operation(summary = "Oturumdan ayrıl (yalnız kendisi)")
    @ApiResponse(responseCode = "204", description = "Ayrıldı")
    @ApiResponse(responseCode = "400", description = "Geçersiz numara",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "401", description = "Giriş yapılmamış",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "403", description = "Yetki yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Oturum yok veya kullanıcı bu oturumda değil",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "409", description = "Kayıt aynı anda değişiyor",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    public ResponseEntity<Void> oturumdanAyril(@PathVariable Long id, @PathVariable Long userId,
                                               Authentication girisYapan) {
        katilimServisi.leave(id, userId, CurrentUser.id(girisYapan));
        return ResponseEntity.noContent().build();
    }
}
