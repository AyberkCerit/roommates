package com.roommates.common.event;

/** {@code QUEUE_CHANGED}: bu video eklendi, değişti ya da silindi; kuyruk baştan okunur (sıralar kaymış olabilir). */
public record QueueChanged(Long videoId) {
}
