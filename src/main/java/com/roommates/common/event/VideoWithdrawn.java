package com.roommates.common.event;

/**
 * Kuyruktaki video siliniyor ya da artık başka bir YouTube videosunu gösteriyor. Oda olayı değildir, istemciye
 * gitmez; değişikliğin transaction'ı içinde, oda kilidi altında yayınlanır.
 */
public record VideoWithdrawn(Long roomId, Long videoId) {
}
