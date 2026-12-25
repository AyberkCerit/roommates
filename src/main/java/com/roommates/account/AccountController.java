package com.roommates.account;

import jakarta.validation.Valid;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.roommates.account.dto.AccountDeletionRequest;
import com.roommates.account.dto.HistoryResponse;
import com.roommates.account.dto.MePatchRequest;
import com.roommates.account.dto.MeResponse;
import com.roommates.account.dto.PasswordChangeRequest;
import com.roommates.common.error.ErrorResponse;
import com.roommates.common.security.CurrentUser;
import com.roommates.common.web.PageQuery;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;

@RestController
@RequestMapping("/api/me")
@Tag(name = "Hesabım", description = "Giriş yapan kullanıcının kendi hesabı")
public class AccountController {
    private final AccountService hesapServisi;
    private final HistoryService gecmisServisi;

    public AccountController(AccountService hesapServisi, HistoryService gecmisServisi) {
        this.hesapServisi = hesapServisi;
        this.gecmisServisi = gecmisServisi;
    }

    @GetMapping
    @Operation(summary = "Kendi profilini getir")
    @ApiResponse(responseCode = "200", description = "Profil döndü")
    @ApiResponse(responseCode = "401", description = "Giriş yapılmamış",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    public MeResponse profiliGetir(Authentication kimlik) {
        return hesapServisi.find(CurrentUser.id(kimlik));
    }

    @PatchMapping
    @Operation(summary = "Görünen adı ve e-postayı güncelle (sadece gönderilen alanlar değişir)")
    @ApiResponse(responseCode = "200", description = "Güncellendi")
    @ApiResponse(responseCode = "400", description = "Geçersiz istek veya gövdede id var",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "401", description = "Giriş yapılmamış",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "409", description = "E-posta zaten var veya kayıt aynı anda değişiyor",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    public MeResponse profiliGuncelle(Authentication kimlik, @Valid @RequestBody MePatchRequest istek) {
        return hesapServisi.patch(CurrentUser.id(kimlik), istek);
    }

    @PutMapping("/password")
    @Operation(summary = "Mevcut parolayı doğrulayarak parolayı değiştir")
    @ApiResponse(responseCode = "204", description = "Parola değişti")
    @ApiResponse(responseCode = "400", description = "Geçersiz istek veya mevcut parola hatalı",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "401", description = "Giriş yapılmamış",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "409", description = "Kayıt aynı anda değişiyor",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    public ResponseEntity<Void> parolayiDegistir(Authentication kimlik,
                                                 @Valid @RequestBody PasswordChangeRequest istek) {
        hesapServisi.changePassword(CurrentUser.id(kimlik), istek);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping
    @Operation(summary = "Parolayı doğrulayarak kendi hesabını sil (HSP-07, HSP-10)")
    @ApiResponse(responseCode = "204", description = "Hesap silindi")
    @ApiResponse(responseCode = "400", description = "Geçersiz istek, parola hatalı veya etkin son yönetici",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "401", description = "Giriş yapılmamış",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "409", description = "Kullanıcının odaları veya kaydı aynı anda değişiyor",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    public ResponseEntity<Void> hesabiSil(Authentication kimlik,
                                          @Valid @RequestBody AccountDeletionRequest istek) {
        hesapServisi.delete(CurrentUser.id(kimlik), istek);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/history")
    @Operation(summary = "Kendi geçmişini getir: tamamlanan mülakatlar, çalışma katılımları, toplam odak süresi")
    @ApiResponse(responseCode = "200", description = "Geçmiş döndü")
    @ApiResponse(responseCode = "400", description = "Geçersiz sayfa değeri",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "401", description = "Giriş yapılmamış",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    public HistoryResponse gecmisiGetir(
            Authentication kimlik,
            @Parameter(description = "Sayfa numarası, 0'dan başlar; iki liste için ortaktır")
            @RequestParam(defaultValue = PageQuery.DEFAULT_PAGE) int page,
            @Parameter(description = "Sayfadaki kayıt sayısı, 1-100; iki liste için ortaktır")
            @RequestParam(defaultValue = PageQuery.DEFAULT_SIZE) int size) {
        return gecmisServisi.find(CurrentUser.id(kimlik), new PageQuery(page, size, null));
    }
}
