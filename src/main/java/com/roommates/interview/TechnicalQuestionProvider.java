package com.roommates.interview;
import java.util.List;

public class TechnicalQuestionProvider implements QuestionProvider {
    private static final List<String> QUESTIONS=List.of(
            "Bu konunun temel kavramlarını kendi sözlerinizle anlatır mısınız?",
            "Bu konuyu kullandığınız bir çalışmanızı anlatır mısınız?",
            "Bu konuda en sık yapılan hata sizce nedir ve nasıl önlenir?",
            "Bu konuyu hiç bilmeyen birine nasıl anlatırdınız?",
            "Bu konuda karşılaştığınız bir sorunu ve çözümünüzü anlatır mısınız?"
    );
    @Override
    public String nextQuestion(String topic, String excludedQuestion) {
        return QuestionBank.pick(QUESTIONS, topic, excludedQuestion);
    }
}
