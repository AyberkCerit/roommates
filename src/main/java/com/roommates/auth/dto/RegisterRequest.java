package com.roommates.auth.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

// Rol, aktiflik ve id istemciden alınmaz; gövdede gelirse yok sayılır.
@JsonIgnoreProperties(ignoreUnknown = true)
public record RegisterRequest(

        @NotBlank
        @Pattern(regexp = "^[A-Za-z0-9._-]{3,50}$",
                message = "3-50 karakter olmalı; yalnız harf, rakam, '.', '_' ve '-' içerebilir")
        String username,

        @NotBlank @Email @Size(max = 100)
        String email,

        @NotBlank @Size(max = 100)
        String displayName,

        @NotBlank @Size(min = 8, max = 72)
        String password
) {
    // Spring ayrıntılı günlükte istek gövdesini yazar; parola ve e-posta orada görünmemeli.
    @Override
    public String toString() {
        return "RegisterRequest[username=" + username + ", email=***, displayName=" + displayName
                + ", password=***]";
    }
}
