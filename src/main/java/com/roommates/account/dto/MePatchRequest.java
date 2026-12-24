package com.roommates.account.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

@JsonIgnoreProperties(ignoreUnknown = true)
public record MePatchRequest(

        Long id,

        @Pattern(regexp = "(?s).*\\S.*", message = "boş olamaz") @Size(max = 100)
        String displayName,

        // @Email boş metni geçerli sayar.
        @Email @Size(min = 1, max = 100)
        String email
) {
    // Spring ayrıntılı günlükte istek gövdesini yazar; e-posta orada görünmemeli.
    @Override
    public String toString() {
        return "MePatchRequest[id=" + id + ", displayName=" + displayName + ", email=***]";
    }
}
