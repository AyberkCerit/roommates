package com.roommates.study;

import java.net.URI;

import jakarta.validation.Valid;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.support.ServletUriComponentsBuilder;

import com.roommates.common.error.ErrorResponse;
import com.roommates.common.security.CurrentUser;
import com.roommates.common.web.PageQuery;
import com.roommates.common.web.PageResponse;
import com.roommates.study.dto.StudySessionCreateRequest;
import com.roommates.study.dto.StudySessionPatchRequest;
import com.roommates.study.dto.StudySessionResponse;
import com.roommates.study.dto.StudySessionUpdateRequest;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@RestController
@RequestMapping("/api/study-sessions")
@Tag(name = "Çalışma oturumları", description = "Çalışma odalarındaki ortak zamanlayıcılı oturumlar")
public class StudySessionController {
    private final StudySessionService oturumServisi;

    public StudySessionController(StudySessionService oturumServisi) {
        this.oturumServisi = oturumServisi;
    }

    @GetMapping
    @Operation(summary = "Üyesi olunan odalardaki çalışma oturumlarını sayfalı listele (roomId ve status filtresi)")
    @ApiResponse(responseCode = "200", description = "Sayfa döndü")
    @ApiResponse(responseCode = "400", description = "Geçersiz filtre, sayfa veya sıralama değeri",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Filtredeki oda yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "401", description = "Giriş yapılmamış",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "403", description = "Yetki yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    public PageResponse<StudySessionResponse> oturumlariListele(
            @Parameter(description = "Verilmezse üyesi olunan bütün odalar")
            @RequestParam(required = false) Long roomId,
            @RequestParam(required = false) StudySessionStatus status,
            @Parameter(description = "Sayfa numarası, 0'dan başlar")
            @RequestParam(defaultValue = PageQuery.DEFAULT_PAGE) int page,
            @Parameter(description = "Sayfadaki kayıt sayısı, 1-100")
            @RequestParam(defaultValue = PageQuery.DEFAULT_SIZE) int size,
            @Parameter(description = "alan,asc|desc; alanlar: id, title. "
                    + "Verilmezse id,desc")
            @RequestParam(required = false) String sort,
            Authentication girisYapan) {
        return oturumServisi.findAll(roomId, status, CurrentUser.id(girisYapan),
                new PageQuery(page, size, sort));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Çalışma oturumunu numarasıyla getir (yalnız oda üyeleri)")
    @ApiResponse(responseCode = "200", description = "Oturum bulundu")
    @ApiResponse(responseCode = "400", description = "id sayı değil",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Oturum yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "401", description = "Giriş yapılmamış",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "403", description = "Yetki yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    public StudySessionResponse oturumGetir(@PathVariable Long id, Authentication girisYapan) {
        return oturumServisi.findById(id, CurrentUser.id(girisYapan));
    }

    @PostMapping
    @Operation(summary = "Yeni çalışma oturumu aç (yalnız sahip veya moderatör; süre verilmezse varsayılan "
            + "25/5 dakika)")
    @ApiResponse(responseCode = "201", description = "Oturum oluşturuldu")
    @ApiResponse(responseCode = "400", description = "Geçersiz istek veya oda çalışma odası değil",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Oda yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "401", description = "Giriş yapılmamış",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "403", description = "Yetki yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "409", description = "Kayıt aynı anda değişiyor",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    public ResponseEntity<StudySessionResponse> oturumEkle(@Valid @RequestBody StudySessionCreateRequest istek,
                                                           Authentication girisYapan) {
        StudySessionResponse yeniOturum = oturumServisi.create(istek, CurrentUser.id(girisYapan));

        URI adres = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(yeniOturum.id())
                .toUri();

        return ResponseEntity.created(adres).body(yeniOturum);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Çalışma oturumunu tamamen güncelle (yalnız sahip veya moderatör; durum yalnız "
            + "PLANNED → RUNNING → FINISHED ilerler, oda değişmez; süreler yalnız PLANNED iken değişir)")
    @ApiResponse(responseCode = "200", description = "Güncellendi")
    @ApiResponse(responseCode = "400", description = "Geçersiz istek, durum geçişi, başlamış oturumda süre "
            + "değişikliği veya başka roomId",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Oturum yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "401", description = "Giriş yapılmamış",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "403", description = "Yetki yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "409", description = "Odada çalışan bir oturum var veya kayıt aynı anda değişiyor",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    public StudySessionResponse oturumGuncelle(@PathVariable Long id,
                                               @Valid @RequestBody StudySessionUpdateRequest istek,
                                               Authentication girisYapan) {
        return oturumServisi.update(id, istek, CurrentUser.id(girisYapan));
    }

    @PatchMapping("/{id}")
    @Operation(summary = "Çalışma oturumunu kısmen güncelle (yalnız sahip veya moderatör; ör. sadece durumunu "
            + "RUNNING yap, oda değişmez; süreler yalnız PLANNED iken değişir)")
    @ApiResponse(responseCode = "200", description = "Güncellendi")
    @ApiResponse(responseCode = "400", description = "Geçersiz istek, durum geçişi, başlamış oturumda süre "
            + "değişikliği, başka roomId veya gövdede id var",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Oturum yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "401", description = "Giriş yapılmamış",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "403", description = "Yetki yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "409", description = "Odada çalışan bir oturum var veya kayıt aynı anda değişiyor",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    public StudySessionResponse oturumKismenGuncelle(@PathVariable Long id,
                                                     @Valid @RequestBody StudySessionPatchRequest istek,
                                                     Authentication girisYapan) {
        return oturumServisi.patch(id, istek, CurrentUser.id(girisYapan));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Çalışma oturumunu sil (yalnız sahip veya moderatör; biten oturum silinmez)")
    @ApiResponse(responseCode = "204", description = "Silindi")
    @ApiResponse(responseCode = "404", description = "Oturum yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "401", description = "Giriş yapılmamış",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "403", description = "Yetki yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "400", description = "Geçersiz numara veya biten oturum",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "409", description = "Kayıt aynı anda değişiyor",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    public ResponseEntity<Void> oturumSil(@PathVariable Long id, Authentication girisYapan) {
        oturumServisi.delete(id, CurrentUser.id(girisYapan));
        return ResponseEntity.noContent().build();
    }
}
