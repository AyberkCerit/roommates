package com.roommates.playback.dto;

/**
 * {@code /app/rooms/{roomId}/playback} gövdesi.
 *
 * @param videoId         {@code LOAD}'da zorunlu; diğerlerinde gönderilirse yüklü video olmalı
 * @param positionSeconds {@code SEEK}'te zorunlu; {@code PAUSE} yok sayar, konumu sunucu hesaplar
 */
public record PlaybackCommand(Action action, Long videoId, Double positionSeconds) {
    public enum Action {
        LOAD, PLAY, PAUSE, SEEK
    }
}
