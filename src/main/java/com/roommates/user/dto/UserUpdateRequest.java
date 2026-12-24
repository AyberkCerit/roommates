package com.roommates.user.dto;

import java.util.Set;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

@JsonIgnoreProperties(ignoreUnknown = true)
public record UserUpdateRequest(

        @NotBlank @Size(max = 50)
        String username,

        @NotBlank @Size(min = 8, max = 72)
        String password,

        @NotBlank @Email @Size(max = 100)
        String email,

        @NotBlank @Size(max = 100)
        String displayName,

        @NotEmpty
        Set<String> roles,

        @NotNull
        Boolean enabled
) {
    // Spring ayrıntılı günlükte istek gövdesini yazar; parola ve e-posta orada görünmemeli.
    @Override
    public String toString() {
        return "UserUpdateRequest[username=" + username + ", password=***, email=***"
                + ", displayName=" + displayName + ", roles=" + roles + ", enabled=" + enabled + "]";
    }
}
