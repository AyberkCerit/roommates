package com.roommates.coach;

import java.util.List;

import com.roommates.interview.InterviewCategory;

/**
 * Modele giden her şey. {@code topic} ve {@code focus} kullanıcı metnidir ve {@link UserText#clean}'den geçmiş
 * olmalıdır; {@code focus} verilmediyse boştur.
 */
public record CoachPrompt(String topic, InterviewCategory category, CoachLevel level, String focus,
                          List<KnowledgeSection> sections) {

    /**
     * Modelin beklenen madde olarak seçebileceği not ifadeleri. İfadenin numarası, bütün bölümler boyunca 1'den başlayan
     * sırasıdır. Yalnız {@link #sections} okunur; kullanıcı metni buraya giremez.
     */
    public List<Statement> statements() {
        return sections.stream()
                .flatMap(bolum -> StatementSplitter.split(bolum.text()).stream()
                        .map(ifade -> new Statement(bolum, ifade)))
                .toList();
    }

    public record Statement(KnowledgeSection section, String text) {
    }
}
