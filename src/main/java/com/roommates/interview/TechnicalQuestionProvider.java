package com.roommates.interview;
import java.util.List;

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
        return QuestionBank.pick(QUESTIONS, topic, excludedQuestion);
    }
}
