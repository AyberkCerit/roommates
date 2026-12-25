package com.roommates.coach;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import java.util.List;

import org.junit.jupiter.api.Test;

class SimilarityThresholdTest {

    @Test
    void choose_takesTheMiddleOfTheGapThatSeparatesTheTopics() {
        SimilarityThreshold secim = SimilarityThreshold.choose(List.of(0.8, 0.6, 0.7), List.of(0.4, 0.3));

        assertThat(secim.value()).isEqualTo(0.5, within(1e-9));
        assertThat(secim.mean()).isEqualTo(1);
        assertThat(secim).extracting(SimilarityThreshold::coveredFound, SimilarityThreshold::outsideRejected)
                .containsExactly(3L, 2L);
    }

    /** İki grup eşit ağırlıktadır: 4 konudan birini kaybetmek, 2 dış konudan birini kaçırmaktan ucuzdur. */
    @Test
    void choose_weighsTheGroupsEqually() {
        SimilarityThreshold secim = SimilarityThreshold.choose(List.of(0.5, 0.7, 0.8, 0.9), List.of(0.6, 0.2));

        assertThat(secim.value()).isEqualTo(0.65, within(1e-9));
        assertThat(secim.mean()).isEqualTo(0.875);
    }

    /** 0,2-0,3 ile 0,5-0,8 aralıklarının ortalaması aynıdır. */
    @Test
    void choose_betweenEqualValuesTakesTheWidestInterval() {
        SimilarityThreshold secim = SimilarityThreshold.choose(List.of(0.3, 0.8), List.of(0.2, 0.5));

        assertThat(secim.mean()).isEqualTo(0.75);
        assertThat(secim.from()).isEqualTo(0.5);
        assertThat(secim.to()).isEqualTo(0.8);
        assertThat(secim.value()).isEqualTo(0.65, within(1e-9));
    }

    /** 0,5'in altında ve üstünde ortalama aynıdır; üstteki aralık daha geniştir. */
    @Test
    void choose_acceptsAScoreThatOccursInBothGroups() {
        SimilarityThreshold secim = SimilarityThreshold.choose(List.of(0.5, 0.95), List.of(0.5, 0.1));

        assertThat(secim.mean()).isEqualTo(0.75);
        assertThat(secim.value()).isEqualTo(0.725, within(1e-9));
    }
}
