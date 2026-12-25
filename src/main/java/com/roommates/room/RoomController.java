package com.roommates.room;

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
import com.roommates.room.dto.RoomCreateRequest;
import com.roommates.room.dto.RoomPatchRequest;
import com.roommates.room.dto.RoomResponse;
import com.roommates.room.dto.RoomUpdateRequest;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@RestController
@RequestMapping("/api/rooms")
@Tag(name = "Odalar", description = "İzleme, çalışma ve mülakat odaları")
public class RoomController {
    private final RoomService odaServisi;

    public RoomController(RoomService odaServisi) {
        this.odaServisi = odaServisi;
    }

    @GetMapping
    @Operation(summary = "Açık odaları ve üyesi olunan özel odaları sayfalı listele "
            + "(ada göre arama; type ve visibility filtresi)")
    @ApiResponse(responseCode = "200", description = "Sayfa döndü")
    @ApiResponse(responseCode = "400", description = "Geçersiz filtre, sayfa veya sıralama değeri",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "401", description = "Giriş yapılmamış",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    public PageResponse<RoomResponse> odalariListele(
            @RequestParam(required = false) RoomType type,
            @RequestParam(required = false) RoomVisibility visibility,
            @Parameter(description = "Adda geçen metin; büyük/küçük harf ayrımı yok, "
                    + "yalnız ı ile I ayrı harf sayılır")
            @RequestParam(required = false) String q,
            @Parameter(description = "Sayfa numarası, 0'dan başlar")
            @RequestParam(defaultValue = PageQuery.DEFAULT_PAGE) int page,
            @Parameter(description = "Sayfadaki kayıt sayısı, 1-100")
            @RequestParam(defaultValue = PageQuery.DEFAULT_SIZE) int size,
            @Parameter(description = "alan,asc|desc; alanlar: name, createdAt. "
                    + "Verilmezse createdAt,desc")
            @RequestParam(required = false) String sort,
            Authentication girisYapan) {
        RoomSearch filtre = new RoomSearch(type, visibility, q, CurrentUser.id(girisYapan));
        return odaServisi.findAll(filtre, new PageQuery(page, size, sort));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Odayı numarasıyla getir (özel odayı yalnız üyeleri görür)")
    @ApiResponse(responseCode = "200", description = "Oda bulundu")
    @ApiResponse(responseCode = "404", description = "Oda yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "401", description = "Giriş yapılmamış",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "403", description = "Yetki yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "400", description = "Geçersiz numara",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    public RoomResponse odaGetir(@PathVariable Long id, Authentication girisYapan) {
        return odaServisi.findById(id, CurrentUser.id(girisYapan));
    }

    @PostMapping
    @Operation(summary = "Yeni oda aç (sahip, giriş yapan kullanıcıdır; mülakat odası 2 kişiliktir)")
    @ApiResponse(responseCode = "201", description = "Oda oluşturuldu")
    @ApiResponse(responseCode = "400", description = "Geçersiz istek",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "401", description = "Giriş yapılmamış",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "409", description = "Kayıt aynı anda değişiyor",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    public ResponseEntity<RoomResponse> odaEkle(@Valid @RequestBody RoomCreateRequest istek,
                                                Authentication girisYapan) {
        RoomResponse yeniOda = odaServisi.create(istek, CurrentUser.id(girisYapan));

        URI adres = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{id}")
                .buildAndExpand(yeniOda.id())
                .toUri();

        return ResponseEntity.created(adres).body(yeniOda);
    }

    @PutMapping("/{id}")
    @Operation(summary = "Odayı tamamen güncelle (yalnız sahip; bütün zorunlu alanlar gönderilir, tip değişmez)")
    @ApiResponse(responseCode = "200", description = "Güncellendi")
    @ApiResponse(responseCode = "400", description = "Geçersiz istek",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Oda yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "401", description = "Giriş yapılmamış",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "403", description = "Yetki yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "409", description = "Kayıt aynı anda değişiyor",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    public RoomResponse odaGuncelle(@PathVariable Long id, @Valid @RequestBody RoomUpdateRequest istek,
                                    Authentication girisYapan) {
        return odaServisi.update(id, istek, CurrentUser.id(girisYapan));
    }

    @PatchMapping("/{id}")
    @Operation(summary = "Odayı kısmen güncelle (yalnız sahip; sadece gönderilen alanlar değişir, tip değişmez; "
            + "alan boşaltmak için PUT kullanılır)")
    @ApiResponse(responseCode = "200", description = "Güncellendi")
    @ApiResponse(responseCode = "400", description = "Geçersiz istek veya gövdede id var",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Oda yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "401", description = "Giriş yapılmamış",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "403", description = "Yetki yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "409", description = "Kayıt aynı anda değişiyor",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    public RoomResponse odaKismenGuncelle(@PathVariable Long id, @Valid @RequestBody RoomPatchRequest istek,
                                          Authentication girisYapan) {
        return odaServisi.patch(id, istek, CurrentUser.id(girisYapan));
    }

    @DeleteMapping("/{id}")
    @Operation(summary = "Odayı sil (sahip veya yönetici; üyelikleri, videoları ve oturumlarıyla birlikte)")
    @ApiResponse(responseCode = "204", description = "Silindi")
    @ApiResponse(responseCode = "404", description = "Oda yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "401", description = "Giriş yapılmamış",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "403", description = "Yetki yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "400", description = "Geçersiz numara",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "409", description = "Kayıt aynı anda değişiyor",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    public ResponseEntity<Void> odaSil(@PathVariable Long id, Authentication girisYapan) {
        odaServisi.delete(id, CurrentUser.id(girisYapan), CurrentUser.isAdmin(girisYapan));
        return ResponseEntity.noContent().build();
    }
}
