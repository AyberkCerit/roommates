package com.roommates.coach;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.roommates.interview.InterviewCategory;
import com.roommates.support.CapturedLogs;

class KnowledgeIndexTest {
    private static final int PARCA_SAYISI = 9;

    @TempDir
    Path klasor;

    private Path notlar;
    private Path indeksDosyasi;

    @BeforeEach
    void notlariKopyala() throws IOException {
        notlar = Files.createDirectory(klasor.resolve("notes"));
        indeksDosyasi = klasor.resolve("data/knowledge-index.json");
        for (String ad : List.of("koleksiyonlar.md", "jpa-transaction.md", "davranissal-star.md")) {
            try (var kaynak = getClass().getResourceAsStream("/coach/notes/" + ad)) {
                Files.copy(kaynak, notlar.resolve(ad));
            }
        }
    }

    @Test
    void search_returnsAtMostFourPartsBestFirst() {
        var indeks = indeks(new FakeEmbeddingModel());

        assertThat(indeks.search("ekip", InterviewCategory.TECHNICAL)).hasSize(4);
        assertThat(indeks.search("hashmap", InterviewCategory.TECHNICAL)).first()
                .satisfies(p -> {
                    assertThat(p.section()).isEqualTo("HashMap nasıl çalışır");
                    assertThat(p.text()).startsWith("HashMap, anahtarın");
                });
    }

    @Test
    void search_filtersByCategory() {
        var indeks = indeks(new FakeEmbeddingModel());

        // Dört teknik parça da "ekip" sorgusuna uyar; süzme ilk dörtten sonra yapılsaydı sonuç boş kalabilirdi.
        assertThat(indeks.search("ekip anlaşmazlık", InterviewCategory.BEHAVIORAL))
                .extracting(KnowledgeSection::docId).containsExactly("davranissal-star");
        assertThat(indeks.search("ekip", InterviewCategory.TECHNICAL))
                .extracting(KnowledgeSection::category).containsOnly(InterviewCategory.TECHNICAL);
    }

    @Test
    void search_belowThreshold_returnsEmpty() {
        var indeks = indeks(new FakeEmbeddingModel());

        assertThat(indeks.search("yemek tarifi", InterviewCategory.TECHNICAL)).isEmpty();
    }

    @Test
    void index_isReusedWhenNotesUnchanged() throws IOException {
        var ilk = new FakeEmbeddingModel();
        indeks(ilk).ensureReady();
        assertThat(ilk.embeddedDocuments()).isEqualTo(PARCA_SAYISI);

        var ikinci = new FakeEmbeddingModel();
        var yenidenAcilan = indeks(ikinci);
        yenidenAcilan.ensureReady();
        assertThat(ikinci.embeddedDocuments()).isZero();
        assertThat(yenidenAcilan.search("hashmap", InterviewCategory.TECHNICAL)).isNotEmpty();

        var not = notlar.resolve("koleksiyonlar.md");
        Files.writeString(not, Files.readString(not).replace("kova seçer", "kova belirler"));
        var ucuncu = new FakeEmbeddingModel();
        indeks(ucuncu).ensureReady();
        assertThat(ucuncu.embeddedDocuments()).isEqualTo(PARCA_SAYISI);
    }

    @Test
    void index_isRebuiltWhenEmbeddingModelChanges() {
        indeks(new FakeEmbeddingModel()).ensureReady();

        var baska = new FakeEmbeddingModel();
        indeks(baska, "baska-model").ensureReady();

        assertThat(baska.embeddedDocuments()).isEqualTo(PARCA_SAYISI);
    }

    @Test
    void index_isRebuiltWhenFileIsDamagedOrMissing() throws IOException {
        indeks(new FakeEmbeddingModel()).ensureReady();
        var saglam = Files.readString(indeksDosyasi);

        Files.writeString(indeksDosyasi, saglam.substring(0, saglam.length() / 2));
        var yarim = new FakeEmbeddingModel();
        indeks(yarim).ensureReady();
        assertThat(yarim.embeddedDocuments()).isEqualTo(PARCA_SAYISI);

        Files.delete(indeksDosyasi);
        var kayip = new FakeEmbeddingModel();
        indeks(kayip).ensureReady();
        assertThat(kayip.embeddedDocuments()).isEqualTo(PARCA_SAYISI);
        try (var dosyalar = Files.list(indeksDosyasi.getParent())) {
            assertThat(dosyalar).extracting(d -> d.getFileName().toString())
                    .containsExactlyInAnyOrder("knowledge-index.json", "knowledge-index.json.sha256");
        }
    }

    @Test
    void index_worksInMemoryWhenFileCannotBeWritten() throws IOException {
        Files.writeString(indeksDosyasi.getParent(), "klasör değil, dosya");

        try (var gunluk = new CapturedLogs("com.roommates.coach")) {
            assertThat(indeks(new FakeEmbeddingModel()).search("hashmap", InterviewCategory.TECHNICAL)).isNotEmpty();
            assertThat(gunluk.messages()).filteredOn(m -> m.contains("yazılamadı")).hasSize(1);
            assertThat(gunluk.messages()).noneMatch(m -> m.contains("HashMap"));
        }
    }

    @Test
    void ensureReady_concurrentCallsBuildOnce() throws Exception {
        var model = new FakeEmbeddingModel();
        model.delayMillis(20);
        var indeks = indeks(model);
        var bariyer = new CyclicBarrier(2);

        try (var havuz = Executors.newFixedThreadPool(2)) {
            var gorevler = List.of(havuz.submit(() -> {
                bariyer.await();
                indeks.ensureReady();
                return null;
            }), havuz.submit(() -> {
                bariyer.await();
                indeks.ensureReady();
                return null;
            }));
            for (var gorev : gorevler) {
                gorev.get();
            }
        }

        assertThat(model.embeddedDocuments()).isEqualTo(PARCA_SAYISI);
    }

    @Test
    void unreachableModel_isReportedAndRecoveredFrom() {
        var model = new FakeEmbeddingModel();
        var indeks = indeks(model);

        model.unreachable(true);
        assertThatExceptionOfType(CoachUnavailableException.class).isThrownBy(indeks::ensureReady);
        assertThatExceptionOfType(CoachUnavailableException.class)
                .isThrownBy(() -> indeks.search("hashmap", InterviewCategory.TECHNICAL));

        model.unreachable(false);
        assertThat(indeks.search("hashmap", InterviewCategory.TECHNICAL)).isNotEmpty();

        model.unreachable(true);
        assertThatExceptionOfType(CoachUnavailableException.class)
                .isThrownBy(() -> indeks.search("hashmap", InterviewCategory.TECHNICAL));
    }

    private KnowledgeIndex indeks(FakeEmbeddingModel model) {
        return indeks(model, "sahte-model");
    }

    private KnowledgeIndex indeks(FakeEmbeddingModel model, String modelAdi) {
        return new KnowledgeIndex(new KnowledgeLoader(notlar.toUri() + "*.md"), model, modelAdi, indeksDosyasi, 0.5);
    }
}
