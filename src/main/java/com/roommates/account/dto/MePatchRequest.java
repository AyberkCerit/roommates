package com.roommates.account.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Size;

import com.roommates.common.validation.NullOrNotBlank;

@JsonIgnoreProperties(ignoreUnknown = true)
public record MePatchRequest(

        Long id,

        @NullOrNotBlank @Size(max = 100)
        String displayName,

        // @Email boş metni geçerli sayar.
        @NullOrNotBlank @Email @Size(max = 100)
        String email
) {
    // Spring ayrıntılı günlükte istek gövdesini yazar; e-posta orada görünmemeli.
    @Override
    public String toString() {
        return "MePatchRequest[id=" + id + ", displayName=" + displayName + ", email=***]";
    }
}
