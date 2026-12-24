package com.roommates.auth.dto;

import jakarta.validation.constraints.NotBlank;

public record LoginRequest(
        @NotBlank String username,
        @NotBlank String password
) {
    // Spring ayrıntılı günlükte istek gövdesini yazar; parola orada görünmemeli.
    @Override
    public String toString() {
        return "LoginRequest[username=" + username + ", password=***]";
    }
}
