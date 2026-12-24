package com.roommates.account.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

@JsonIgnoreProperties(ignoreUnknown = true)
public record PasswordChangeRequest(

        @NotBlank
        String currentPassword,

        @NotBlank @Size(min = 8, max = 72)
        String newPassword
) {
    // Spring ayrıntılı günlükte istek gövdesini yazar; parolalar orada görünmemeli.
    @Override
    public String toString() {
        return "PasswordChangeRequest[currentPassword=***, newPassword=***]";
    }
}
