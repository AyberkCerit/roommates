package com.roommates.coach;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;

/** Davranışını testin belirlediği model; gelen istemleri saklar. */
class FakeCoachModel implements CoachModel {
    private final List<CoachPrompt> istemler = new CopyOnWriteArrayList<>();
    private volatile Function<CoachPrompt, CoachModelResult> davranis;

    FakeCoachModel() {
        reset();
    }

    /** Verilen kaynak numaralarıyla geçerli bir cevap: 100 istem ve 40 cevap token'ı. */
    static CoachModelResult answer(Integer... kaynaklar) {
        return new CoachModelResult("HashMap çakışmayı nasıl çözer?", List.of("Kova seçilir", "equals çağrılır",
                "Kova ağaca döner"), "Peki ya hashCode sabitse?", List.of(kaynaklar), 100, 40);
    }

    void reset() {
        istemler.clear();
        davranis = istem -> answer(1);
    }

    /** Cevapları sırayla verir; sonuncusu yinelenir. */
    void answers(CoachModelResult... sirayla) {
        davranis = istem -> sirayla[Math.min(istemler.size(), sirayla.length) - 1];
    }

    void behaves(Function<CoachPrompt, CoachModelResult> yeni) {
        davranis = yeni;
    }

    List<CoachPrompt> prompts() {
        return List.copyOf(istemler);
    }

    @Override
    public CoachModelResult generate(CoachPrompt istem) {
        istemler.add(istem);
        return davranis.apply(istem);
    }
}
