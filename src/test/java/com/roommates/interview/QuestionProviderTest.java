package com.roommates.interview;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import org.junit.jupiter.api.Test;

/** MUL-05: ikinci turun sorusu ilk turunkinden farklıdır. */
class QuestionProviderTest {
    private static final List<QuestionProvider> SAGLAYICILAR =
            List.of(new TechnicalQuestionProvider(), new BehavioralQuestionProvider());

    @Test
    void excludedQuestion_isNeverChosenAgain_evenUnderAnotherTopic() {
        for (QuestionProvider saglayici : SAGLAYICILAR) {
            Set<String> banka = sorular(saglayici, null);
            assertThat(banka).hasSize(5);
            for (String haric : banka) {
                String sade = haric.substring("Java bağlamında: ".length());
                for (String ilkTur : List.of(haric, "Eski konu bağlamında: " + sade, sade,
                        "  " + sade.toUpperCase(Locale.ROOT) + "  ",
                        sade.toUpperCase(Locale.forLanguageTag("tr")),
                        sade.toLowerCase(Locale.forLanguageTag("tr")).replace("?", ""),
                        "Konu: " + sade.replace("?", " ?!"), sade.replace("?", "."))) {
                    assertThat(sorular(saglayici, ilkTur)).hasSize(4).doesNotContain(haric);
                }
            }
        }
    }

    /** Yeniden yazılmış bir soru tanınmaz; bu bilinen bir sınırdır. */
    @Test
    void aReworkedQuestion_excludesNothing() {
        for (QuestionProvider saglayici : SAGLAYICILAR) {
            assertThat(sorular(saglayici, "Java hakkında ne biliyorsunuz?")).hasSize(5);
        }
    }

    private static Set<String> sorular(QuestionProvider saglayici, String haric) {
        Set<String> secilenler = new HashSet<>();
        for (int i = 0; i < 500; i++) {
            secilenler.add(saglayici.nextQuestion("Java", haric));
        }
        return secilenler;
    }
}
