package com.roommates.room.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import com.roommates.room.RoomRole;

/**
 * Kurallar serviste denetlenir; gövdesi okunabilen yetkisiz istek, içeriği ne olursa olsun 403 alır.
 * Okunamayan gövde servise ulaşmadan 400 döner.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record MemberPatchRequest(Long id, RoomRole role) {
}
