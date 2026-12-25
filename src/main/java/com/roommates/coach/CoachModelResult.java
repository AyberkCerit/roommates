package com.roommates.coach;

import java.util.List;
import java.util.Locale;

/**
 * Modelin denetlenmemiş cevabı; model istenen biçime uymayabilir. Model madde yazmaz, {@link CoachPrompt#statements()}
 * içinden numara seçer. Cevap okunamadıysa alanlar {@code null}, token sayıları yine doludur.
 */
public record CoachModelResult(String question, List<Integer> pointNumbers, String followUp, Integer promptTokens,
                               Integer completionTokens) {
    static final int MIN_POINTS = 3;
    static final int MAX_POINTS = 5;

    /**
     * İki soru dolu, soru işaretli ve birbirinden farklı mı; numaralar yeterli sayıda, yinelenmeyen ve verilen
     * {@code statementCount} ifadenin içinde mi?
     */
    boolean isUsable(int statementCount) {
        return soruMu(question)
                && soruMu(followUp)
                && !sade(question).equals(sade(followUp))
                && pointNumbers != null
                && pointNumbers.size() >= MIN_POINTS && pointNumbers.size() <= MAX_POINTS
                && pointNumbers.stream().allMatch(no -> no != null && no >= 1 && no <= statementCount)
                && pointNumbers.stream().distinct().count() == pointNumbers.size();
    }

    /** Soru işareti olmayan metin çoğunlukla modelin kendi kendine konuşmasıdır. */
    private static boolean soruMu(String metin) {
        return metin != null && metin.contains("?");
    }

    private static String sade(String metin) {
        return metin.strip().toLowerCase(Locale.ROOT);
    }
}
