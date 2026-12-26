package com.roommates.common.event;

/**
 * Hesap devre dışı bırakıldı ya da silindi: açık bağlantıları kapanır. Oda olayı değildir, kimseye yayınlanmaz;
 * yalnız durum gerçekten değiştiğinde, değişikliğin transaction'ı içinde yayınlanır.
 */
public record AccountAccessEnded(Long userId) {
}
