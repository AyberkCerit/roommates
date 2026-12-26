package com.roommates.realtime.dto;

import java.util.List;

import com.roommates.study.StudyPhase;

/**
 * Odanın abonelik anındaki durumu; henüz tutulmayan alanlar {@code null}.
 *
 * @param playback      ortak oynatma durumu; F20'ye kadar hep {@code null}
 * @param phase         çalışan oturumun evresi; çalışan oturum yoksa {@code null}
 * @param onlineUserIds bağlı üyeler; F21'e kadar hep {@code null}
 */
public record RoomStateResponse(Object playback, StudyPhase phase, List<Long> onlineUserIds) {
}
