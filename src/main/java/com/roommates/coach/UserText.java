package com.roommates.coach;

import java.util.regex.Pattern;

/** Kullanıcının yazdığı metni dil modeline gitmeden önce zararsız, tek satırlık veriye çevirir. */
final class UserText {
    private static final Pattern GORUNMEZ = Pattern.compile("\\p{Cf}+");
    private static final Pattern BOSLUK = Pattern.compile("[\\p{Z}\\p{Cc}]+");
    /**
     * Ollama, kullanıcı metninde de {@code <|im_end|>} gibi dizileri modelin denetim belirtecine çevirir; onunla
     * kullanıcı mesajı kapatılıp yeni bir sistem mesajı açılabilir. Açılıştaki {@code <} işaretinden sonra giren
     * boşluk diziyi düz metin yapar.
     */
    private static final Pattern BELIRTEC_BASI =
            Pattern.compile("<(?=\\||/?(?:think|tool_call|tool_response|tts_\\w+)>)");
    /**
     * Tam genişlikli {@code @} ve noktalar da sayılır. Alan adının son parçası harflerden oluşur; böylece
     * {@code react@18.2.0} gibi sürümler adres sayılmaz.
     */
    private static final Pattern E_POSTA = Pattern.compile("[^\\s@＠﹫<>()\\[\\],;:\"]+[@＠﹫]"
            + "(?:[\\p{L}\\p{M}\\p{N}-]+[.．。｡])+[\\p{L}\\p{M}]+");

    private UserText() {
    }

    /**
     * Metni tek satıra indirir, blok işaretlerini ve modelin denetim belirteçlerini bozar, e-posta adreslerini
     * maskeler. Diğer karakterler olduğu gibi kalır; {@code null} boş metin olur.
     */
    static String clean(String text) {
        if (text == null) {
            return "";
        }
        // Görünmezler en önce atılır: sonra atılsalar iki yanları birleşip adres ya da belirteç oluştururdu.
        String temiz = GORUNMEZ.matcher(text).replaceAll("");
        temiz = BOSLUK.matcher(temiz).replaceAll(" ");
        temiz = temiz.replace(SpringAiCoachModel.MARKER_OPEN, '[').replace(SpringAiCoachModel.MARKER_CLOSE, ']');
        temiz = BELIRTEC_BASI.matcher(temiz).replaceAll("< ");
        temiz = E_POSTA.matcher(temiz).replaceAll("[e-posta]");
        return temiz.strip();
    }
}
