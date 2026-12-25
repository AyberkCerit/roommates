package com.roommates.study;

/**
 * Oturumun bir andaki ortak evresi.
 *
 * @param round            1'den başlayan tur; {@code DONE} ise son tur
 * @param remainingSeconds evrenin bitmesine kalan süre, yukarı yuvarlanır; {@code DONE} ise 0
 */
public record StudyPhase(Kind kind, int round, long remainingSeconds) {
    public enum Kind {
        FOCUS,
        BREAK,
        DONE
    }
}
