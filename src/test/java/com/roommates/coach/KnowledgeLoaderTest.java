package com.roommates.coach;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import com.roommates.interview.InterviewCategory;

class KnowledgeLoaderTest {
    private static final String GECERLI = """
            ---
            id: ornek
            title: Örnek
            category: TECHNICAL
            license: CC BY 4.0
            origin: Test verisi
            ---

            # Örnek

            ## Birinci
            Birinci bölümün metni.

            ## İkinci
            İkinci bölümün metni.
            """;

    @TempDir
    Path klasor;

    @Test
    @Disabled("notes arrive in a separate commit")
    void load_readsAllNotes() {
        var parcalar = new KnowledgeLoader("classpath:knowledge/*.md").load();

        Map<String, InterviewCategory> notlar = parcalar.stream().collect(Collectors.toMap(
                KnowledgeSection::docId, KnowledgeSection::category, (ilk, _) -> ilk));
        var t = InterviewCategory.TECHNICAL;
        assertThat(notlar).containsExactlyInAnyOrderEntriesOf(Map.ofEntries(
                Map.entry("java-temelleri", t), Map.entry("nesne-yonelimli", t), Map.entry("koleksiyonlar", t),
                Map.entry("hata-yonetimi", t), Map.entry("spring-ioc", t), Map.entry("http-rest", t),
                Map.entry("jpa-transaction", t), Map.entry("sql-iliskiler", t), Map.entry("guvenlik-jwt", t),
                Map.entry("test", t), Map.entry("docker-dagitim", t),
                Map.entry("davranissal-star", InterviewCategory.BEHAVIORAL)));
        assertThat(parcalar).allSatisfy(parca -> {
            assertThat(parca.docTitle()).isNotBlank();
            assertThat(parca.section()).isNotBlank();
            assertThat(parca.text()).isNotBlank();
        });
        // Sayı sınırları yükleyicide değil burada denetlenir; test notları küçük kalabilsin.
        Map<String, Map<String, Integer>> kelimeler = parcalar.stream().collect(Collectors.groupingBy(
                KnowledgeSection::docId, Collectors.toMap(KnowledgeSection::section,
                        p -> p.text().split("\\s+").length, Integer::sum)));
        assertThat(kelimeler).allSatisfy((not, bolumler) -> {
            assertThat(bolumler).as(not).hasSizeBetween(6, 10);
            assertThat(bolumler).allSatisfy((bolum, sayi) -> assertThat(sayi).as(not + " / " + bolum)
                    .isBetween(80, 250));
        });
    }

    @Test
    void load_makesOnePartPerSection() {
        var parcalar = new KnowledgeLoader("classpath:coach/notes/*.md").load();

        assertThat(parcalar).filteredOn(p -> p.docId().equals("koleksiyonlar"))
                .extracting(KnowledgeSection::section)
                .containsExactly("HashMap nasıl çalışır", "ArrayList ve LinkedList", "Kod örneği",
                        "Ekipte kod incelemesi", "Ekipte ölçüm");
        assertThat(parcalar).filteredOn(p -> p.section().equals("Kod örneği")).singleElement()
                .satisfies(p -> assertThat(p.text()).startsWith("Aşağıdaki blokta")
                        .contains("## bu satır başlık değildir").endsWith("```"));
        assertThat(parcalar).filteredOn(p -> p.docId().equals("davranissal-star")).singleElement()
                .satisfies(p -> {
                    assertThat(p.docTitle()).isEqualTo("STAR Yöntemi");
                    assertThat(p.category()).isEqualTo(InterviewCategory.BEHAVIORAL);
                });
    }

    @Test
    void load_splitsOnlyOverlongSections() throws IOException {
        var cumle = "Transaction sınırı servis katmanında başlar ve aynı katmanda biter. ";
        yaz("ornek.md", GECERLI.replace("Birinci bölümün metni.", cumle.repeat(200)));

        var parcalar = yukle();

        assertThat(parcalar).filteredOn(p -> p.section().equals("Birinci")).hasSizeGreaterThan(1)
                .allSatisfy(p -> assertThat(p.text()).isNotBlank().hasSizeLessThan(cumle.length() * 100));
        assertThat(parcalar).filteredOn(p -> p.section().equals("İkinci")).hasSize(1);
    }

    @Test
    void load_acceptsWindowsLineEndings() throws IOException {
        yaz("ornek.md", GECERLI.replace("\n", "\r\n"));

        assertThat(yukle()).extracting(KnowledgeSection::text)
                .containsExactly("Birinci bölümün metni.", "İkinci bölümün metni.");
    }

    @Test
    void load_withoutNotes_returnsEmpty() {
        assertThat(new KnowledgeLoader("classpath:coach/yok/*.md").load()).isEmpty();
    }

    static Stream<Arguments> bozukNotlar() {
        return Stream.of(
                Arguments.of("front matter yok", GECERLI.replaceFirst("---", "")),
                Arguments.of("front matter kapanmıyor", "---\nid: ornek\n"),
                Arguments.of("eksik anahtar", GECERLI.replace("license: CC BY 4.0\n", "")),
                Arguments.of("bilinmeyen anahtar", GECERLI.replace("license:", "lisans: x\nlicense:")),
                Arguments.of("bilinmeyen kategori", GECERLI.replace("TECHNICAL", "TEKNIK")),
                Arguments.of("id dosya adından farklı", GECERLI.replace("id: ornek", "id: baska")),
                Arguments.of("başlık title'dan farklı", GECERLI.replace("# Örnek", "# Başka")),
                Arguments.of("başlık yok", GECERLI.replace("# Örnek\n", "")),
                Arguments.of("başlık iki kez", GECERLI.replace("# Örnek\n", "# Örnek\n# Örnek\n")),
                Arguments.of("bölümden sonra başlık", GECERLI + "# Örnek\n"),
                Arguments.of("bölümden önce metin", GECERLI.replace("# Örnek\n", "# Örnek\nGiriş.\n")),
                Arguments.of("yinelenen bölüm", GECERLI.replace("## İkinci", "## Birinci")),
                Arguments.of("boş bölüm", GECERLI.replace("İkinci bölümün metni.", "")),
                Arguments.of("bölüm yok", GECERLI.substring(0, GECERLI.indexOf("## Birinci"))),
                Arguments.of("kapanmayan kod bloğu", GECERLI.replace("Birinci bölümün", "```\nBirinci bölümün")));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("bozukNotlar")
    void load_rejectsMalformedNote_namingTheFile(String durum, String icerik) throws IOException {
        yaz("ornek.md", icerik);

        assertThatIllegalStateException().isThrownBy(this::yukle).withMessageContaining("ornek.md");
    }

    @ParameterizedTest
    @ValueSource(strings = {"##Bitişik", "### Alt başlık", "# Başka", "##"})
    void load_rejectsMistypedHeading_namingTheFileAndLine(String satir) throws IOException {
        yaz("ornek.md", GECERLI.replace("Birinci bölümün metni.", "Birinci bölümün metni.\n" + satir));

        // Eklenen satır dosyanın 13. satırıdır.
        assertThatIllegalStateException().isThrownBy(this::yukle)
                .withMessageContaining("ornek.md").withMessageContaining("13. satır");
    }

    private void yaz(String ad, String icerik) throws IOException {
        Files.writeString(klasor.resolve(ad), icerik);
    }

    private List<KnowledgeSection> yukle() {
        return new KnowledgeLoader(klasor.toUri() + "*.md").load();
    }
}
