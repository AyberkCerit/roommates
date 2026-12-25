package com.roommates.coach;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

class StatementSplitterTest {

    @Test
    void split_takesSentencesOfParagraphsAndWholeListItems() {
        assertThat(StatementSplitter.split("""
                Kapsülleme nesnenin durumunu korur. Kural tek sınıfta durur!

                Soyut sınıfın kurucusu olabilir. bcrypt tuzu kendisi üretir.
                - **Yığın (stack):** Metot bitince çerçeve kalkar. Nesneler orada yaşamaz.
                - Yönetilen nesne bağlama bağlıdır.

                1. Bean gerekiyorsa proxy ile sarılır.
                2. **Yeşil:** En basit kod yazılır."""))
                .containsExactly(
                        "Kapsülleme nesnenin durumunu korur.",
                        "Kural tek sınıfta durur!",
                        "Soyut sınıfın kurucusu olabilir.",
                        "bcrypt tuzu kendisi üretir.",
                        "Yığın (stack): Metot bitince çerçeve kalkar. Nesneler orada yaşamaz.",
                        "Yönetilen nesne bağlama bağlıdır.",
                        "Bean gerekiyorsa proxy ile sarılır.",
                        "Yeşil: En basit kod yazılır.");
    }

    @Test
    void split_keepsBackticksAndWhatIsInsideThem() {
        assertThat(StatementSplitter.split("**Kural:** `\"/api/**\"` adresi herkese açıktır."))
                .containsExactly("Kural: `\"/api/**\"` adresi herkese açıktır.");
    }

    /** Her metin tek ifadedir; içindeki nokta, ünlem ve soru işaretleri cümle sonu değildir. */
    @ParameterizedTest
    @ValueSource(strings = {
            "Saat `Clock.fixed(a). Sonra` ile testte sabitlenir.",
            "Testte `Instant.now()` yerine Clock.systemUTC() gibi bir saat kullanılır.",
            "Görüşmeci \"Yöneticin iki işi de isterse? Peki sonra?\" diye devam edebilir.",
            "Adaydan \"Bunu yaşamadım. Olsaydı önce sorardım.\" cümlesi beklenir.",
            "Liste (sıra korunur. Tekrar da olur.) kuyruk için uygundur.",
            "Sıralı yapılar, örn. TreeMap ve benzerleri, anahtarı sıralı tutar.",
            "Oturum, istek vb. Kapsamlar yalnız web uygulamasında geçerlidir.",
            "Ayrıntı için bkz. HashMap belgesinin ilk bölümü.",
            "Dizi varsayılan ayarda 13. kayıtta iki katına çıkar.",
            "Mülakatın 2. Aşaması kod yazdırır ve kısa sürer.",
            "Kural 8.0.16 sürümünden ve Java 9.0'dan beri geçerlidir.",
            "Bir sorgu SELECT ... WHERE biçiminde yazılır ve süzülür."})
    void split_doesNotCutInside(String metin) {
        assertThat(StatementSplitter.split(metin)).containsExactly(metin);
    }

    @Test
    void split_cutsAfterAClosingQuoteThatEndsTheSentence() {
        assertThat(StatementSplitter.split(
                "Bilmediğini açıkça söyle: \"Bunu hiç kullanmadım.\" Uydurmak en riskli seçenektir."))
                .containsExactly("Bilmediğini açıkça söyle: \"Bunu hiç kullanmadım.\"",
                        "Uydurmak en riskli seçenektir.");
    }

    static Stream<Arguments> secilemeyenler() {
        return Stream.of(
                Arguments.of("kod bloğu", """
                        ```java
                        Bu kod satırı bir cümleye benziyor.
                        ```"""),
                Arguments.of("başlık", "## Bir başlık cümle gibi yazılmış."),
                Arguments.of("tablo", """
                        | İşlem | Maliyet burada yazar. |
                        |---|---|
                        | Ekleme | Sabit zamanda biter. |"""),
                Arguments.of("iki noktayla biten parça", "Çözüm yolları şu dört maddede toplanır:"),
                Arguments.of("soru", "Süreç takıldı mı, yeniden başlatmak gerekir mi?"),
                Arguments.of("tırnak içinde soru", "- \"Kod incelemesi nasıl yapılıyor? Ne kadar sürüyor?\""),
                Arguments.of("içinde soru olan madde", "- **Durum:** Olay nerede ve ne zaman geçti? Bir cümle yeter."),
                Arguments.of("üç sözcük", "Kilit bedava değildir."));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("secilemeyenler")
    void split_leavesOut(String ad, String metin) {
        assertThat(StatementSplitter.split("Önceki ifade listede kalır.\n\n" + metin + "\n\nSonraki ifade de listede kalır."))
                .containsExactly("Önceki ifade listede kalır.", "Sonraki ifade de listede kalır.");
    }

    /** Kurgusal örnek aday adına uydurulmuş cevaptır; beklenen madde olarak gösterilemez. */
    static Stream<Arguments> kurgusalOrnekler() {
        return Stream.of(
                Arguments.of("liste", """
                        STAR ile kurgusal bir örnek yanıt:

                        - **Durum:** Projede kuyruğu bellekte tutmak istedim.
                        - **Sonuç:** Kararı birlikte not ettik."""),
                Arguments.of("paragraf", """
                        Kurgusal bir örnek yanıt:

                        "Üçüncü sınıf öğrencisiyim. Oda modülünü ben yazdım." """),
                Arguments.of("aynı satırdaki alıntı",
                        "Kurgusal bir örnek cümle: \"Arayüzü takım yazdı. Yetki kısmını ben üstlendim.\""),
                Arguments.of("liste maddesinin içi",
                        "- Bildiğin en yakın konuya bağla. Kurgusal örnek: \"İyimser kilidi kullandım.\""));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("kurgusalOrnekler")
    void split_leavesOutInventedExamples(String ad, String metin) {
        assertThat(StatementSplitter.split("Yanıt gerçek bir olaya dayanır.\n\n" + metin + "\n\nYanıtı kısa tutmak beklenir."))
                .containsExactly("Yanıt gerçek bir olaya dayanır.", "Yanıtı kısa tutmak beklenir.");
    }

    @Test
    void split_keepsTheSentencesBeforeAnInventedExample() {
        assertThat(StatementSplitter.split("İşe yarayan sıra bugünden geriye gider. Kurgusal bir örnek yanıt:\n\n"
                + "\"Öğrenciyim.\"\n\n- Metni ezberlemek doğal durmaz."))
                .containsExactly("İşe yarayan sıra bugünden geriye gider.", "Metni ezberlemek doğal durmaz.");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Bu yüzden kilit ilk sorgu olmalıdır.",
            "Böylece uygulama sınıfı sonradan değişebilir.",
            "Örnekte parola ayarı bilerek yoktur.",
            "Burada kapasite aynı değerde kalır.",
            "- Bunun yerine tarih aralığı yazılır.",
            "Spring de bunu proxy ile yapar.",
            "O durumda seçim kodda yapılır.",
            "İkincisi her yazmada diziyi kopyalar.",
            "Çözüm, ana sınıfı kök pakete koymaktır.",
            "1. A transaction'ı üye sayısını okur."})
    void split_leavesOutSentencesThatPointBackwards(String metin) {
        assertThat(StatementSplitter.split(metin + "\n\nSonraki ifade listede kalır."))
                .containsExactly("Sonraki ifade listede kalır.");
    }

    /** "Yazılmaması gerekenler" listesinin çıplak maddesi, girişi görünmeyince yazılması gereken gibi okunur. */
    @Test
    void split_leavesOutBareItemsOfAListOfMistakes() {
        assertThat(StatementSplitter.split("""
                Kayda yazılmaması gerekenler:

                - Erişim token'ları ve veritabanı bağlantı bilgileri.
                - Parolalar, hatalı girilmiş olsa bile. Yanlış parola doğrusuna benzeyebilir.

                Yararlı olanlar şunlardır:

                - İstek kimliği ve işlem adı."""))
                .containsExactly("Parolalar, hatalı girilmiş olsa bile. Yanlış parola doğrusuna benzeyebilir.",
                        "İstek kimliği ve işlem adı.");
    }

    /** Açılışlar bütün sözcüktür; kod ve alıntı içinde ya da cümlenin ilerisinde geçen sözcük sayılmaz. */
    @ParameterizedTest
    @ValueSource(strings = {
            "Bulutta container sanal makinede çalışır.",
            "Oracle ayrı bir JRE sunmuyor.",
            "Büyük O gösterimi sabit çarpanları saklar.",
            "O, açık/kapalı: Yeni davranış kodu değiştirmeden eklenir.",
            "Kopya, kaynağın o andaki değiştirilemez hâlidir.",
            "Sorgu `select o from Oda o` biçiminde yazılır.",
            "\"O bu işi bilmiyordu\" demek olumsuz izlenim bırakır.",
            "Çözümleme sırasında token ve imzası denetlenir.",
            "Kovada başka kayıt varsa liste kullanılır, bu yüzden arama yavaşlar."})
    void split_keepsSentencesThatStandAlone(String metin) {
        assertThat(StatementSplitter.split(metin)).containsExactly(metin);
    }

    /** Beklenen maddeler buradan gelir: her ifade bölümünde aynen geçer ve hiçbir bölüm koçu maddesiz bırakmaz. */
    @Test
    void split_everySectionOfTheNotes() {
        List<KnowledgeSection> bolumler = new KnowledgeLoader("classpath:knowledge/*.md").load();
        assertThat(bolumler).hasSize(118).extracting(bolum -> bolum.docId() + bolum.section()).doesNotHaveDuplicates();

        assertThat(bolumler).allSatisfy(bolum -> {
            // Bölünme ile aynı temizlik, ama elle: liste ve kalın yazı işaretleri dışında metne dokunulmaz.
            String isaretsiz = bolum.text().replaceAll("(?m)^(?:- |\\d+\\. )", "").replace("**", "");
            List<String> ifadeler = StatementSplitter.split(bolum.text());
            assertThat(ifadeler).as(bolum.docId() + " / " + bolum.section()).hasSizeGreaterThanOrEqualTo(3)
                    .doesNotHaveDuplicates()
                    .allSatisfy(ifade -> {
                        assertThat(isaretsiz).contains(ifade);
                        assertThat(ifade.split(" ")).hasSizeGreaterThanOrEqualTo(4);
                        assertThat(ifade).doesNotContain("```", "**", "\n").doesNotStartWith("- ")
                                .doesNotStartWith("|").doesNotEndWith(":").doesNotEndWith("?")
                                .doesNotContainIgnoringCase("kurgusal");
                    });
        });
    }

    /** Notlardaki on kurgusal örneğin hiçbir cümlesi seçilemez. */
    @Test
    void split_offersNoInventedAnswerOfTheNotes() {
        Pattern kurgusalOrnek = Pattern.compile("[Kk]urgusal[^\n:]*:\\s*((?:- .+\n?)+|\"[^\"]+\")");
        List<String> ornekler = new ArrayList<>();
        List<String> ifadeler = new ArrayList<>();
        for (KnowledgeSection bolum : new KnowledgeLoader("classpath:knowledge/davranissal-star.md").load()) {
            kurgusalOrnek.matcher(bolum.text()).results().forEach(e -> ornekler.add(e.group(1).replace("**", "")));
            ifadeler.addAll(StatementSplitter.split(bolum.text()));
        }

        assertThat(ornekler).hasSize(10);
        assertThat(ifadeler).noneMatch(ifade -> ornekler.stream().anyMatch(ornek -> ornek.contains(ifade)));
    }
}
