package com.roommates.interview;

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
import com.roommates.interview.dto.InterviewSessionCreateRequest;
import com.roommates.interview.dto.InterviewSessionPatchRequest;
import com.roommates.interview.dto.InterviewSessionResponse;
import com.roommates.interview.dto.InterviewSessionUpdateRequest;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@RestController
@RequestMapping("/api/interview-sessions")
@Tag(name = "Mülakat oturumları", description = "Mülakat odalarındaki mülakatçı ve aday eşleşmeleri")
public class InterviewSessionController {
    private final InterviewSessionService mulakatServisi;

    public InterviewSessionController(InterviewSessionService mulakatServisi) {
        this.mulakatServisi = mulakatServisi;
    }

    @GetMapping
    @Operation(summary = "Üyesi olunan odalardaki mülakat oturumlarını sayfalı listele (roomId ve status filtresi)")
    @ApiResponse(responseCode = "200", description = "Sayfa döndü")
    @ApiResponse(responseCode = "400", description = "Geçersiz filtre, sayfa veya sıralama değeri",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Filtredeki oda yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "401", description = "Giriş yapılmamış",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "403", description = "Yetki yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    public PageResponse<InterviewSessionResponse> mulakatlariListele(
            @Parameter(description = "Verilmezse üyesi olunan bütün odalar")
            @RequestParam(required = false) Long roomId,
            @RequestParam(required = false) InterviewStatus status,
            @Parameter(description = "Sayfa numarası, 0'dan başlar")
            @RequestParam(defaultValue = PageQuery.DEFAULT_PAGE) int page,
            @Parameter(description = "Sayfadaki kayıt sayısı, 1-100")
            @RequestParam(defaultValue = PageQuery.DEFAULT_SIZE) int size,
            @Parameter(description = "alan,asc|desc; alanlar: scheduledAt, id. "
                    + "Verilmezse scheduledAt,desc")
            @RequestParam(required = false) String sort,
            Authentication girisYapan) {
        return mulakatServisi.findAll(roomId, status, CurrentUser.id(girisYapan),
                new PageQuery(page, size, sort));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Mülakat oturumunu numarasıyla getir (yalnız oda üyeleri)")
    @ApiResponse(responseCode = "200", description = "Oturum bulundu")
    @ApiResponse(responseCode = "404", description = "Oturum yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "401", description = "Giriş yapılmamış",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "403", description = "Yetki yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "400", description = "Geçersiz numara",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    public InterviewSessionResponse mulakatGetir(@PathVariable Long id, Authentication girisYapan) {
        return mulakatServisi.findById(id, CurrentUser.id(girisYapan));
    }

    @PostMapping
    @Operation(summary = "Yeni mülakat oturumu aç (her oda üyesi; soru kategoriye göre sunucuda seçilir)")
    @ApiResponse(responseCode = "201", description = "Oturum oluşturuldu")
    @ApiResponse(responseCode = "400", description = "Geçersiz istek, oda mülakat odası değil, mülakatçı ile aday "
            + "aynı veya biri odanın üyesi değil",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Oda, mülakatçı veya aday yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "401", description = "Giriş yapılmamış",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "403", description = "Yetki yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "409", description = "Kayıt aynı anda değişiyor",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    public ResponseEntity<InterviewSessionResponse> mulakatEkle(@Valid @RequestBody InterviewSessionCreateRequest istek,
                                                                Authentication girisYapan) {
        InterviewSessionResponse yeniMulakat = mulakatServisi.create(istek, CurrentUser.id(girisYapan));

        URI adres = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(yeniMulakat.id())
                .toUri();

        return ResponseEntity.created(adres).body(yeniMulakat);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Mülakat oturumunu tamamen güncelle (yalnız oturumun iki katılımcısı; durum yalnız bir "
            + "adım ilerler ve onu o turun mülakatçısı ilerletir, oda değişmez)")
    @ApiResponse(responseCode = "200", description = "Güncellendi")
    @ApiResponse(responseCode = "400", description = "Geçersiz istek, başka bir roomId, odanın üyesi olmayan yeni "
            + "katılımcı, durumda geri dönüş veya atlama, başlamış mülakatta alan değişikliği veya tamamlanmış "
            + "mülakat",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Oturum veya yeni katılımcı yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "401", description = "Giriş yapılmamış",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "403", description = "Yetki yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "409", description = "Kayıt aynı anda değişiyor",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    public InterviewSessionResponse mulakatGuncelle(@PathVariable Long id,
                                                    @Valid @RequestBody InterviewSessionUpdateRequest istek,
                                                    Authentication girisYapan) {
        return mulakatServisi.update(id, istek, CurrentUser.id(girisYapan));
    }

    @PatchMapping("/{id}")
    @Operation(summary = "Mülakat oturumunu kısmen güncelle (yalnız oturumun iki katılımcısı; ör. turu ilerlet; "
            + "durum yalnız bir adım ilerler ve onu o turun mülakatçısı ilerletir, oda değişmez)")
    @ApiResponse(responseCode = "200", description = "Güncellendi")
    @ApiResponse(responseCode = "400", description = "Geçersiz istek, başka bir roomId, odanın üyesi olmayan yeni "
            + "katılımcı, durumda geri dönüş veya atlama, başlamış mülakatta alan değişikliği, tamamlanmış mülakat "
            + "veya gövdede id var",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Oturum veya yeni katılımcı yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "401", description = "Giriş yapılmamış",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "403", description = "Yetki yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "409", description = "Kayıt aynı anda değişiyor",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    public InterviewSessionResponse mulakatKismenGuncelle(@PathVariable Long id,
                                                          @Valid @RequestBody InterviewSessionPatchRequest istek,
                                                          Authentication girisYapan) {
        return mulakatServisi.patch(id, istek, CurrentUser.id(girisYapan));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Mülakat oturumunu sil (yalnız oturumun iki katılımcısı; tamamlanmış oturum silinmez)")
    @ApiResponse(responseCode = "204", description = "Silindi")
    @ApiResponse(responseCode = "404", description = "Oturum yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "401", description = "Giriş yapılmamış",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "403", description = "Yetki yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "400", description = "Geçersiz numara veya tamamlanmış mülakat",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "409", description = "Kayıt aynı anda değişiyor",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    public ResponseEntity<Void> mulakatSil(@PathVariable Long id, Authentication girisYapan) {
        mulakatServisi.delete(id, CurrentUser.id(girisYapan));
        return ResponseEntity.noContent().build();
    }
}
