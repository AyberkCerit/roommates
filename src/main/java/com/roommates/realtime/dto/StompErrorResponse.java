package com.roommates.realtime.dto;

/** {@code /user/queue/errors} gövdesi: REST'in aynı hata için vereceği kod ve metin. */
public record StompErrorResponse(int status, String message) {
}
