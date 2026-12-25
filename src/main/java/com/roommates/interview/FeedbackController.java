package com.roommates.interview;

import java.net.URI;
import java.util.List;

import jakarta.validation.Valid;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import com.roommates.common.error.ErrorResponse;
import com.roommates.common.security.CurrentUser;
import com.roommates.interview.dto.FeedbackRequest;
import com.roommates.interview.dto.FeedbackResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@RestController
@RequestMapping("/api/interview-sessions/{id}/feedback")
@Tag(name = "Mülakat geri bildirimi", description = "Tamamlanmış mülakatta katılımcıların birbirine verdiği puanlar")
public class FeedbackController {
    private final FeedbackService geriBildirimServisi;

    public FeedbackController(FeedbackService geriBildirimServisi) {
        this.geriBildirimServisi = geriBildirimServisi;
    }

    @GetMapping
    @Operation(summary = "Oturumda verdiğiniz ve aldığınız geri bildirimler (yalnız oturumun iki katılımcısı)")
    @ApiResponse(responseCode = "200", description = "En çok iki kayıt")
    @ApiResponse(responseCode = "400", description = "Geçersiz istek veya iş kuralı ihlali",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "401", description = "Giriş yapılmamış",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "403", description = "Yetki yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Oturum veya geri bildirim yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    public List<FeedbackResponse> geriBildirimleriListele(@PathVariable Long id, Authentication girisYapan) {
        return geriBildirimServisi.findAll(id, CurrentUser.id(girisYapan));
    }

    @GetMapping("/{feedbackId}")
    @Operation(summary = "Tek geri bildirimi getir (yalnız veren ve alan)")
    @ApiResponse(responseCode = "200", description = "Geri bildirim bulundu")
    @ApiResponse(responseCode = "400", description = "Geçersiz istek veya iş kuralı ihlali",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "401", description = "Giriş yapılmamış",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "403", description = "Yetki yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Oturum veya geri bildirim yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    public FeedbackResponse geriBildirimGetir(@PathVariable Long id, @PathVariable Long feedbackId,
                                              Authentication girisYapan) {
        return geriBildirimServisi.findById(id, feedbackId, CurrentUser.id(girisYapan));
    }

    @PostMapping
    @Operation(summary = "Öbür katılımcıya geri bildirim bırak (tamamlanmış oturumda, kişi başı bir kez)")
    @ApiResponse(responseCode = "201", description = "Geri bildirim bırakıldı")
    @ApiResponse(responseCode = "400", description = "Geçersiz istek veya iş kuralı ihlali",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "401", description = "Giriş yapılmamış",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "403", description = "Yetki yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Oturum veya geri bildirim yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "409", description = "İkinci geri bildirim veya kayıt aynı anda değişiyor",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    public ResponseEntity<FeedbackResponse> geriBildirimBirak(@PathVariable Long id,
                                                              @Valid @RequestBody FeedbackRequest istek,
                                                              Authentication girisYapan) {
        FeedbackResponse yeni = geriBildirimServisi.create(id, istek, CurrentUser.id(girisYapan));

        URI adres = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{feedbackId}")
                .buildAndExpand(yeni.id())
                .toUri();

        return ResponseEntity.created(adres).body(yeni);
    }

    @PutMapping("/{feedbackId}")
    @Operation(summary = "Geri bildirimi düzenle (yalnız yazan, gönderdikten sonraki 24 saat içinde)")
    @ApiResponse(responseCode = "200", description = "Güncellendi")
    @ApiResponse(responseCode = "400", description = "Geçersiz istek veya iş kuralı ihlali",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "401", description = "Giriş yapılmamış",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "403", description = "Yetki yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Oturum veya geri bildirim yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "409", description = "İkinci geri bildirim veya kayıt aynı anda değişiyor",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    public FeedbackResponse geriBildirimDuzenle(@PathVariable Long id, @PathVariable Long feedbackId,
                                                @Valid @RequestBody FeedbackRequest istek,
                                                Authentication girisYapan) {
        return geriBildirimServisi.update(id, feedbackId, istek, CurrentUser.id(girisYapan));
    }
}
