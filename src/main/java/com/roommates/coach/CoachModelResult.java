package com.roommates.coach;

import java.util.List;
import java.util.Locale;

/**
 * Modelin denetlenmemiş cevabı; model istenen biçime uymayabilir. Cevap okunamadıysa alanlar {@code null},
 * token sayıları yine doludur.
 */
public record CoachModelResult(String question, List<String> expectedPoints, String followUp,
                               List<Integer> sourceNumbers, Integer promptTokens, Integer completionTokens) {
    static final int MIN_POINTS = 3;
    static final int MAX_POINTS = 6;

    /**
     * İki soru dolu, soru işaretli ve birbirinden farklı mı, maddeler dolu ve yinelenmiyor mu, kaynak numaraları
     * verilen {@code sectionCount} bölümün içinde mi?
     */
    boolean isUsable(int sectionCount) {
        return soruMu(question)
                && soruMu(followUp)
                && !sade(question).equals(sade(followUp))
                && expectedPoints != null
                && expectedPoints.size() >= MIN_POINTS && expectedPoints.size() <= MAX_POINTS
                && expectedPoints.stream().allMatch(CoachModelResult::dolu)
                && expectedPoints.stream().map(CoachModelResult::sade).distinct().count() == expectedPoints.size()
                && sourceNumbers != null
                && !sourceNumbers.isEmpty()
                && sourceNumbers.stream().allMatch(no -> no != null && no >= 1 && no <= sectionCount);
    }

    private static boolean dolu(String metin) {
        return metin != null && !metin.isBlank();
    }

    /** Soru işareti olmayan metin çoğunlukla modelin kendi kendine konuşmasıdır. */
    private static boolean soruMu(String metin) {
        return dolu(metin) && metin.contains("?");
    }

    private static String sade(String metin) {
        return metin.strip().toLowerCase(Locale.ROOT);
    }
}
