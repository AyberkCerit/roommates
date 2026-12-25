package com.roommates.room;

import java.net.URI;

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
import com.roommates.room.dto.BanResponse;
import com.roommates.room.dto.JoinRequest;
import com.roommates.room.dto.MemberPatchRequest;
import com.roommates.room.dto.MemberResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@RestController
@RequestMapping("/api/rooms/{roomId}")
@Tag(name = "Oda üyeleri", description = "Katılma, ayrılma, moderatörlük, çıkarma ve engeller")
public class MemberController {
    private final MemberService uyeServisi;

    public MemberController(MemberService uyeServisi) {
        this.uyeServisi = uyeServisi;
    }

    @PostMapping("/members")
    @Operation(summary = "Odaya katıl (gövde isteğe bağlı; özel oda davet kodu ister)")
    @ApiResponse(responseCode = "201", description = "Odaya katıldı")
    @ApiResponse(responseCode = "200", description = "Zaten üyeydi; kayıt değişmedi")
    @ApiResponse(responseCode = "400", description = "Geçersiz davet kodu veya gövde",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "401", description = "Giriş yapılmamış",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "403", description = "Engelli kullanıcı veya özel odaya kodsuz katılma",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Oda yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "409", description = "Oda dolu veya kayıt aynı anda değişiyor",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    public ResponseEntity<MemberResponse> odayaKatil(@PathVariable Long roomId,
                                                     @RequestBody(required = false) JoinRequest istek,
                                                     Authentication girisYapan) {
        String davetKodu = null;
        if (istek != null) {
            davetKodu = istek.inviteCode();
        }
        MemberService.JoinResult sonuc = uyeServisi.join(roomId, CurrentUser.id(girisYapan), davetKodu);

        if (!sonuc.created()) {
            return ResponseEntity.ok(sonuc.member());
        }
        URI adres = ServletUriComponentsBuilder.fromCurrentRequest()
                .path("/{userId}")
                .buildAndExpand(sonuc.member().userId())
                .toUri();
        return ResponseEntity.created(adres).body(sonuc.member());
    }

    @GetMapping("/members")
    @Operation(summary = "Üyeleri sayfalı listele (yalnız oda üyeleri)")
    @ApiResponse(responseCode = "200", description = "Sayfa döndü")
    @ApiResponse(responseCode = "400", description = "Geçersiz sayfa veya sıralama değeri",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "401", description = "Giriş yapılmamış",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "403", description = "Yetki yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Oda yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    public PageResponse<MemberResponse> uyeleriListele(
            @PathVariable Long roomId,
            @Parameter(description = "Sayfa numarası, 0'dan başlar")
            @RequestParam(defaultValue = PageQuery.DEFAULT_PAGE) int page,
            @Parameter(description = "Sayfadaki kayıt sayısı, 1-100")
            @RequestParam(defaultValue = PageQuery.DEFAULT_SIZE) int size,
            @Parameter(description = "alan,asc|desc; alanlar: joinedAt, username. "
                    + "Verilmezse joinedAt,asc")
            @RequestParam(required = false) String sort,
            Authentication girisYapan) {
        return uyeServisi.findMembers(roomId, CurrentUser.id(girisYapan), new PageQuery(page, size, sort));
    }

    @GetMapping("/members/{userId}")
    @Operation(summary = "Üyeyi kullanıcı numarasıyla getir (yalnız oda üyeleri)")
    @ApiResponse(responseCode = "200", description = "Üye bulundu")
    @ApiResponse(responseCode = "400", description = "Geçersiz numara",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "401", description = "Giriş yapılmamış",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "403", description = "Yetki yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Oda veya üye yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    public MemberResponse uyeGetir(@PathVariable Long roomId, @PathVariable Long userId,
                                   Authentication girisYapan) {
        return uyeServisi.findMember(roomId, userId, CurrentUser.id(girisYapan));
    }

    @PatchMapping("/members/{userId}")
    @Operation(summary = "Üyenin rolünü değiştir (yalnız sahip; MODERATOR veya MEMBER)")
    @ApiResponse(responseCode = "200", description = "Güncellendi")
    @ApiResponse(responseCode = "400", description = "Geçersiz rol, hedef oda sahibi veya gövdede id var",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "401", description = "Giriş yapılmamış",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "403", description = "Yetki yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Oda veya üye yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "409", description = "Kayıt aynı anda değişiyor",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    public MemberResponse rolDegistir(@PathVariable Long roomId, @PathVariable Long userId,
                                      @RequestBody MemberPatchRequest istek, Authentication girisYapan) {
        return uyeServisi.changeRole(roomId, userId, CurrentUser.id(girisYapan), istek);
    }

    @DeleteMapping("/members/{userId}")
    @Operation(summary = "Odadan ayrıl (kendi numaran) veya üyeyi çıkarıp engelle (sahip veya moderatör)")
    @ApiResponse(responseCode = "204", description = "Ayrıldı veya çıkarıldı")
    @ApiResponse(responseCode = "400", description = "Oda sahibi ayrılamaz",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "401", description = "Giriş yapılmamış",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "403", description = "Yetki yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Oda veya üye yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "409", description = "Kayıt aynı anda değişiyor",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    public ResponseEntity<Void> uyeCikar(@PathVariable Long roomId, @PathVariable Long userId,
                                         Authentication girisYapan) {
        uyeServisi.remove(roomId, userId, CurrentUser.id(girisYapan));
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/bans")
    @Operation(summary = "Engelleri sayfalı listele, en yeni önce (sahip veya moderatör)")
    @ApiResponse(responseCode = "200", description = "Sayfa döndü")
    @ApiResponse(responseCode = "400", description = "Geçersiz sayfa değeri",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "401", description = "Giriş yapılmamış",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "403", description = "Yetki yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Oda yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    public PageResponse<BanResponse> engelleriListele(
            @PathVariable Long roomId,
            @Parameter(description = "Sayfa numarası, 0'dan başlar")
            @RequestParam(defaultValue = PageQuery.DEFAULT_PAGE) int page,
            @Parameter(description = "Sayfadaki kayıt sayısı, 1-100")
            @RequestParam(defaultValue = PageQuery.DEFAULT_SIZE) int size,
            Authentication girisYapan) {
        return uyeServisi.findBans(roomId, CurrentUser.id(girisYapan), new PageQuery(page, size, null));
    }

    @DeleteMapping("/bans/{userId}")
    @Operation(summary = "Engeli kaldır (sahip veya moderatör)")
    @ApiResponse(responseCode = "204", description = "Engel kaldırıldı")
    @ApiResponse(responseCode = "401", description = "Giriş yapılmamış",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "403", description = "Yetki yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "404", description = "Oda veya engel yok",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "400", description = "Geçersiz numara",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "409", description = "Kayıt aynı anda değişiyor",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    public ResponseEntity<Void> engeliKaldir(@PathVariable Long roomId, @PathVariable Long userId,
                                             Authentication girisYapan) {
        uyeServisi.unban(roomId, userId, CurrentUser.id(girisYapan));
        return ResponseEntity.noContent().build();
    }
}
