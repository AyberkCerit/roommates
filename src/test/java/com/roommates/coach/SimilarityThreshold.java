package com.roommates.coach;

import java.util.Comparator;
import java.util.List;
import java.util.TreeSet;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * Seçilen eşik ve gerekçesi. Kural ölçümden önce konuldu: bulunan konuların ve reddedilen konu dışı konuların
 * oranlarının ortalaması en yüksek olan değer; eşitlikte en geniş aralığın ortası.
 */
record SimilarityThreshold(double value, double from, double to, long coveredFound, int covered, long outsideRejected,
                           int outside) {

    /**
     * @param covered notlarda olan konular için beklenen notun benzerliği
     * @param outside konu dışı konular için en yakın bölümün benzerliği
     */
    static SimilarityThreshold choose(List<Double> covered, List<Double> outside) {
        List<Double> sinirlar = List.copyOf(new TreeSet<>(
                Stream.of(covered, outside, List.of(0.0, 1.0)).flatMap(List::stream).toList()));
        // Ortalama yalnız bir konunun benzerliğinde değişir; iki komşu sınırın arası tek değerdir.
        return IntStream.range(1, sinirlar.size())
                .mapToObj(i -> between(sinirlar.get(i - 1), sinirlar.get(i), covered, outside))
                .max(Comparator.comparingDouble(SimilarityThreshold::mean)
                        .thenComparingDouble(secim -> secim.to - secim.from))
                .orElseThrow();
    }

    private static SimilarityThreshold between(double alt, double ust, List<Double> covered, List<Double> outside) {
        double orta = (alt + ust) / 2;
        return new SimilarityThreshold(orta, alt, ust,
                covered.stream().filter(benzerlik -> benzerlik >= orta).count(), covered.size(),
                outside.stream().filter(benzerlik -> benzerlik < orta).count(), outside.size());
    }

    double mean() {
        return ((double) coveredFound / covered + (double) outsideRejected / outside) / 2;
    }
}
