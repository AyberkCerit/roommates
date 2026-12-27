package com.roommates.interview;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class BehavioralQuestionProvider implements QuestionProvider {
    private static final Logger log = LoggerFactory.getLogger(BehavioralQuestionProvider.class);
    private static final List<String> QUESTIONS= List.of(
            "Bu konuda ekip arkadaşınızla yaşadığınız bir görüş ayrılığını nasıl çözdünüz?",
            "Bu konuda zorlandığınız bir durumu nasıl yönettiğinizi anlatır mısınız?",
            "Bu konuda sorumluluk üstlendiğiniz bir zamanı anlatır mısınız?",
            "Bu konuda yeni bir şey öğrenmeniz gerektiğinde nasıl bir yol izlersiniz?",
            "Bu konuda bir hata yaptığınızda nasıl davrandığınızı anlatır mısınız?"
    );

    public BehavioralQuestionProvider() {
        log.info("Davranışsal soru bankası yüklendi");
    }
    @Override
    public String nextQuestion(String topic, String excludedQuestion) {
        return QuestionBank.pick(QUESTIONS, topic, excludedQuestion);
    }
}
