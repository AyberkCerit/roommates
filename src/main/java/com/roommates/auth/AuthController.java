package com.roommates.auth;

import jakarta.validation.Valid;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.roommates.auth.dto.LoginRequest;
import com.roommates.auth.dto.TokenResponse;
import com.roommates.common.error.ErrorResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;

@RestController
@RequestMapping("/api/auth")
@Tag(name = "Giriş", description = "Token alma")
@SecurityRequirements
public class AuthController {
    private final AuthService girisServisi;

    public AuthController(AuthService girisServisi) {
        this.girisServisi = girisServisi;
    }

    @PostMapping("/login")
    @Operation(summary = "Kullanıcı adı ve parolayla giriş yap, token al")
    @ApiResponse(responseCode = "200", description = "Token üretildi")
    @ApiResponse(responseCode = "400", description = "Geçersiz istek",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    @ApiResponse(responseCode = "401", description = "Kullanıcı adı veya parola hatalı, ya da hesap pasif",
            content = @Content(schema = @Schema(implementation = ErrorResponse.class)))
    public TokenResponse girisYap(@Valid @RequestBody LoginRequest istek) {
        return girisServisi.login(istek);
    }
}
