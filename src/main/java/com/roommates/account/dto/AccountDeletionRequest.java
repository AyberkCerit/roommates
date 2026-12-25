package com.roommates.account.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import jakarta.validation.constraints.NotBlank;

@JsonIgnoreProperties(ignoreUnknown = true)
public record AccountDeletionRequest(

        @NotBlank
        String password
) {
    // Spring ayrıntılı günlükte istek gövdesini yazar; parola orada görünmemeli.
    @Override
    public String toString() {
        return "AccountDeletionRequest[password=***]";
    }
}
