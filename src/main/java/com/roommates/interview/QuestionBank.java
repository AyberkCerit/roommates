package com.roommates.interview;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Pattern;

/** Soru sağlayıcılarının ortak seçimi: bankadan, sorulmuş olmayan rastgele bir soru. */
final class QuestionBank {
    private static final Pattern SONDAKI_NOKTALAMA = Pattern.compile("[\\p{IsPunctuation}\\p{javaWhitespace}]+$");

    private QuestionBank() {
    }

    /**
     * @param excludedQuestion sorulmuş soru veya {@code null}. Onunla biten banka sorusu seçilmez; büyük-küçük harf,
     *                         baştaki ve sondaki boşluk ve sondaki noktalama sayılmaz. Başka sözcüklerle yeniden
     *                         yazılmış soru tanınmaz (bilinen sınır).
     */
    static String pick(List<String> bank, String topic, String excludedQuestion) {
        String sorulan = excludedQuestion == null ? null : sadelestir(excludedQuestion);
        List<String> adaylar = bank.stream()
                .filter(soru -> !ayniSoru(sorulan, sadelestir(soru)))
                .toList();
        return topic + " bağlamında: " + adaylar.get(ThreadLocalRandom.current().nextInt(adaylar.size()));
    }

    // Boşluk aranır: "SQL ..." sorusu "NoSQL ..." sorusunun sonunda da geçer.
    private static boolean ayniSoru(String sorulan, String soru) {
        return sorulan != null && (sorulan.equals(soru) || sorulan.endsWith(" " + soru));
    }

    // Locale.ROOT "I" harfini "i" yapar, "ı" ise olduğu gibi kalır; İ, I, ı ve i bu yüzden tek harf sayılır.
    private static String sadelestir(String soru) {
        String kucuk = soru.strip().replace('İ', 'i').toLowerCase(Locale.ROOT).replace('ı', 'i');
        return SONDAKI_NOKTALAMA.matcher(kucuk).replaceFirst("");
    }
}
