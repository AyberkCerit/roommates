package com.roommates.user.dto;

import java.util.Set;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Size;

import com.roommates.common.validation.NullOrNotBlank;

@JsonIgnoreProperties(ignoreUnknown = true)
public record UserPatchRequest(

        Long id,

        @NullOrNotBlank @Size(max = 50)
        String username,

        @NullOrNotBlank @Size(min = 8, max = 72)
        String password,

        @NullOrNotBlank @Email @Size(max = 100)
        String email,

        @NullOrNotBlank @Size(max = 100)
        String displayName,

        @Size(min = 1)
        Set<String> roles,

        Boolean enabled
) {
    // Spring ayrıntılı günlükte istek gövdesini yazar; parola ve e-posta orada görünmemeli.
    @Override
    public String toString() {
        return "UserPatchRequest[id=" + id + ", username=" + username + ", password=***, email=***"
                + ", displayName=" + displayName + ", roles=" + roles + ", enabled=" + enabled + "]";
    }
}
