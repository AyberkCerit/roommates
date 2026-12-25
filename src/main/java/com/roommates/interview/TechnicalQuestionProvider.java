package com.roommates.interview;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

public class TechnicalQuestionProvider implements QuestionProvider {
    private static final List<String> QUESTIONS=List.of(
        "Java Nedir?",
        "Spring Boot ile ilgili deneyiminiz nedir?",
        "REST API'lerle ilgili deneyiminiz nedir?",
        "SQL veri tabanları ile ilgili deneyiminiz nedir?",
        "NoSQL veri tabanları ile ilgili deneyiminiz nedir?"
    );
    @Override
    public String nextQuestion(String topic, String excludedQuestion) {
        List<String> adaylar = QUESTIONS.stream()
                .filter(soru -> !ayniSoru(excludedQuestion, soru))
                .toList();
        String question = adaylar.get(ThreadLocalRandom.current().nextInt(adaylar.size()));
        return topic + " bağlamında: " + question;
    }

    // Boşluk aranır: "SQL ..." sorusu "NoSQL ..." sorusunun sonunda da geçer.
    private static boolean ayniSoru(String sorulan, String soru) {
        return sorulan != null && (sorulan.equals(soru) || sorulan.endsWith(" " + soru));
    }
}
