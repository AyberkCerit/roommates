package com.roommates.interview;

public interface QuestionProvider {
    /**
     * Konuya uyarlanmış bir soru.
     *
     * @param excludedQuestion sorulmuş soru; onunla biten banka sorusu (konu değişmiş olsa da) seçilmez.
     *                         {@code null} ise bütün banka adaydır. Bankada birden çok soru olduğu için aday kalır.
     */
    String nextQuestion(String topic, String excludedQuestion);
}
