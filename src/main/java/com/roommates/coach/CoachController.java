package com.roommates.coach;

import jakarta.validation.Valid;

import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.roommates.coach.dto.CoachRequest;
import com.roommates.coach.dto.CoachSuggestionResponse;
import com.roommates.common.error.ErrorResponse;
import com.roommates.common.security.CurrentUser;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@RestController
@RequestMapping("/api/interview-sessions/{id}/coach-suggestions")
@Tag(name = "Mülakat koçu", description = "Bilgi notlarına dayanan soru önerileri")
public class CoachController {
    private final CoachService kocServisi;

    public CoachController(CoachService kocServisi) {
        this.kocServisi = kocServisi;
    }

    @PostMapping
    @Operation(summary = "Soru, beklenen cevap maddeleri ve devam sorusu öner (yalnız o anki mülakatçı; günlük "
            + "sınırlı)")
    @ApiResponse(responseCode = "200", description = "Öneri üretildi")
    @ApiResponse(responseCode = "400", description = "Geçersiz istek veya konu bilgi notlarında yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Oturum yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "401", description = "Giriş yapılmamış",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "403", description = "Oturumun mülakatçısı değil veya mülakat tamamlanmış",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "429", description = "Günlük sınır doldu",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "503", description = "Dil modeli cevap vermedi veya kullanılabilir bir öneri üretemedi",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "409", description = "Kayıt aynı anda değişiyor",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    public CoachSuggestionResponse oneriIste(@PathVariable Long id, @Valid @RequestBody CoachRequest istek,
                                             Authentication girisYapan) {
        return kocServisi.suggest(id, istek, CurrentUser.id(girisYapan));
    }
}
