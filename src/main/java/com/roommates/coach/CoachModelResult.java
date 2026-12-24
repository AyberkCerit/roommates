package com.roommates.coach;

import java.util.List;

/**
 * Modelin denetlenmemiş cevabı; model istenen biçime uymayabilir. Cevap okunamadıysa alanlar {@code null},
 * token sayıları yine doludur.
 */
public record CoachModelResult(String question, List<String> expectedPoints, String followUp,
                               List<Integer> sourceNumbers, Integer promptTokens, Integer completionTokens) {
    static final int MIN_POINTS = 3;
    static final int MAX_POINTS = 6;

    /** Bütün alanlar dolu mu ve kaynak numaraları verilen {@code sectionCount} bölümün içinde mi? */
    boolean isUsable(int sectionCount) {
        return dolu(question)
                && dolu(followUp)
                && expectedPoints != null
                && expectedPoints.size() >= MIN_POINTS && expectedPoints.size() <= MAX_POINTS
                && expectedPoints.stream().allMatch(CoachModelResult::dolu)
                && sourceNumbers != null
                && !sourceNumbers.isEmpty()
                && sourceNumbers.stream().allMatch(no -> no != null && no >= 1 && no <= sectionCount);
    }

    private static boolean dolu(String metin) {
        return metin != null && !metin.isBlank();
    }
}
