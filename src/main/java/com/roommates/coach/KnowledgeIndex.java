package com.roommates.coach;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.SimpleVectorStore;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.core.NestedExceptionUtils;

import com.roommates.common.error.CoachUnavailableException;
import com.roommates.interview.InterviewCategory;

/**
 * Not parçalarının vektör indeksi. İlk gerektiğinde kurulur ve dosyaya yazılır; yanındaki
 * {@code .sha256} dosyası hangi içerikten kurulduğunu ve indeks dosyasının bütün olduğunu gösterir.
 */
public class KnowledgeIndex {
    private static final Logger logYazici = LoggerFactory.getLogger(KnowledgeIndex.class);
    private static final int EN_COK_PARCA = 4;
    private static final String KATEGORI = "category";

    /** Bir arama, süren kurulumu en çok bu kadar bekler. */
    private static final Duration BEKLEME_SINIRI = Duration.ofSeconds(30);
    private static final Duration SINIRSIZ = Duration.ofNanos(Long.MAX_VALUE);

    private final Map<String, KnowledgeSection> parcalar = new LinkedHashMap<>();
    private final List<Document> belgeler = new ArrayList<>();
    private final Duration beklemeSiniri;
    private final EmbeddingModel model;
    private final Path indeksDosyasi;
    private final Path ozetDosyasi;
    private final double esik;
    private final String icerikOzeti;
    /** Süren ya da bitmiş tek deneme; yalnız başarısız olmuşsa yenisi başlatılır. */
    private CompletableFuture<SimpleVectorStore> deneme;

    public KnowledgeIndex(KnowledgeLoader loader, EmbeddingModel model, String modelName, Path indexFile,
                          double threshold) {
        this(loader, model, modelName, indexFile, threshold, BEKLEME_SINIRI);
    }

    KnowledgeIndex(KnowledgeLoader loader, EmbeddingModel model, String modelName, Path indexFile,
                   double threshold, Duration waitLimit) {
        StringBuilder gomulen = new StringBuilder(modelName);
        for (KnowledgeSection parca : loader.load()) {
            String id = parca.docId() + "#" + parcalar.size();
            parcalar.put(id, parca);
            // Başlıklar da gömülür: bölüm metni konusunu her cümlede tekrar etmez.
            Document belge = new Document(id, parca.docTitle() + " - " + parca.section() + "\n" + parca.text(),
                    Map.of(KATEGORI, parca.category().name()));
            belgeler.add(belge);
            gomulen.append('\n').append(id).append('\n').append(belge.getText()).append('\n')
                    .append(belge.getMetadata());
        }
        this.model = model;
        this.indeksDosyasi = indexFile.toAbsolutePath();
        this.ozetDosyasi = indeksDosyasi.resolveSibling(indeksDosyasi.getFileName() + ".sha256");
        this.esik = threshold;
        this.beklemeSiniri = waitLimit;
        this.icerikOzeti = sha256(gomulen.toString().getBytes(StandardCharsets.UTF_8));
    }

    /**
     * İndeks hazır değilse dosyadan okur, olmazsa kurar ve bitene kadar bekler. Aynı anda gelen çağrılar,
     * aramalar da dahil, tek denemenin sonucunu paylaşır.
     */
    public void ensureReady() {
        hazirDepo(SINIRSIZ);
    }

    /**
     * Kategoriye uyan ve eşiği geçen en yakın parçalar, en yakını başta. İndeksin kurulması uzarsa vazgeçer;
     * kurulum arka planda sürer.
     */
    public List<KnowledgeSection> search(String query, InterviewCategory category) {
        return nearest(query, category, esik).stream().map(belge -> parcalar.get(belge.getId())).toList();
    }

    /** {@link #search}'ün benzerlikleriyle birlikte sonuçları; eşiğin seçildiği ölçüm onu 0 vererek çağırır. */
    List<Document> nearest(String query, InterviewCategory category, double threshold) {
        SimpleVectorStore hazir = hazirDepo(beklemeSiniri);
        if (parcalar.isEmpty()) {
            return List.of();
        }
        SearchRequest istek = SearchRequest.builder()
                .query(query)
                .topK(EN_COK_PARCA)
                .similarityThreshold(threshold)
                .filterExpression(new FilterExpressionBuilder().eq(KATEGORI, category.name()).build())
                .build();
        try {
            return hazir.similaritySearch(istek);
        } catch (RuntimeException hata) {
            throw new CoachUnavailableException(hata);
        }
    }

    private SimpleVectorStore hazirDepo(Duration sinir) {
        try {
            return suregelenDeneme().get(sinir.toNanos(), TimeUnit.NANOSECONDS);
        } catch (ExecutionException hata) {
            throw new CoachUnavailableException(hata.getCause());
        } catch (TimeoutException hata) {
            throw new CoachUnavailableException(hata);
        } catch (InterruptedException hata) {
            Thread.currentThread().interrupt();
            throw new CoachUnavailableException(hata);
        }
    }

    private synchronized CompletableFuture<SimpleVectorStore> suregelenDeneme() {
        if (deneme == null || deneme.isCompletedExceptionally()) {
            CompletableFuture<SimpleVectorStore> yeni = new CompletableFuture<>();
            Thread.ofVirtual().name("coach-index").start(() -> {
                try {
                    SimpleVectorStore okunan = dosyadanOku();
                    yeni.complete(okunan != null ? okunan : kur());
                } catch (Throwable hata) {
                    // Burada yazılır, çünkü bekleyen herkes vazgeçmiş olabilir. Mesaj yazılmaz: model sunucusunun
                    // cevabını taşıyabilir.
                    logYazici.warn("Bilgi indeksi hazırlanamadı ({}).",
                            NestedExceptionUtils.getMostSpecificCause(hata).getClass().getSimpleName());
                    // Deneme her durumda sonuçlanmalı; yoksa sonraki çağrılar sonsuza dek onu bekler.
                    yeni.completeExceptionally(hata);
                }
            });
            deneme = yeni;
        }
        return deneme;
    }

    private SimpleVectorStore dosyadanOku() {
        try {
            if (!Files.isRegularFile(indeksDosyasi) || !Files.isRegularFile(ozetDosyasi)
                    || !Files.readString(ozetDosyasi).equals(ozetSatirlari(indeksDosyasi))) {
                return null;
            }
            SimpleVectorStore okunan = SimpleVectorStore.builder(model).build();
            okunan.load(indeksDosyasi.toFile());
            return okunan;
        } catch (IOException | RuntimeException hata) {
            logYazici.warn("Bilgi indeksi okunamadı ({}); yeniden kurulacak.", hata.getClass().getSimpleName());
            return null;
        }
    }

    private SimpleVectorStore kur() {
        SimpleVectorStore yeni = SimpleVectorStore.builder(model).build();
        if (belgeler.isEmpty()) {
            return yeni;
        }
        long baslangic = System.nanoTime();
        yeni.add(belgeler);
        logYazici.info("Bilgi indeksi kuruldu: {} parça, {} ms.", belgeler.size(),
                (System.nanoTime() - baslangic) / 1_000_000);
        dosyayaYaz(yeni);
        return yeni;
    }

    /** Yazılamazsa indeks bellekte çalışmaya devam eder; yalnız sonraki açılışta yeniden kurulur. */
    private void dosyayaYaz(SimpleVectorStore yeni) {
        try {
            Files.createDirectories(indeksDosyasi.getParent());
            Path gecici = Files.createTempFile(indeksDosyasi.getParent(), "knowledge-", ".tmp");
            Path geciciOzet = Files.createTempFile(indeksDosyasi.getParent(), "knowledge-", ".tmp");
            try {
                yeni.save(gecici.toFile());
                Files.writeString(geciciOzet, ozetSatirlari(gecici));
                tasi(gecici, indeksDosyasi);
                tasi(geciciOzet, ozetDosyasi);
            } finally {
                Files.deleteIfExists(gecici);
                Files.deleteIfExists(geciciOzet);
            }
        } catch (IOException | RuntimeException hata) {
            logYazici.warn("Bilgi indeksi dosyaya yazılamadı ({}).", hata.getClass().getSimpleName());
        }
    }

    private String ozetSatirlari(Path dosya) throws IOException {
        return icerikOzeti + "\n" + sha256(Files.readAllBytes(dosya)) + "\n";
    }

    private static void tasi(Path kaynak, Path hedef) throws IOException {
        Files.move(kaynak, hedef, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
    }

    private static String sha256(byte[] veri) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(veri));
        } catch (NoSuchAlgorithmException hata) {
            throw new IllegalStateException(hata);
        }
    }
}
