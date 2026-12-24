package com.roommates.coach;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.SimpleVectorStore;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;

import com.roommates.interview.InterviewCategory;

/**
 * Not parçalarının vektör indeksi. İlk gerektiğinde kurulur ve dosyaya yazılır; yanındaki
 * {@code .sha256} dosyası hangi içerikten kurulduğunu ve indeks dosyasının bütün olduğunu gösterir.
 */
public class KnowledgeIndex {
    private static final Logger logYazici = LoggerFactory.getLogger(KnowledgeIndex.class);
    private static final int EN_COK_PARCA = 4;
    private static final String KATEGORI = "category";

    private final Map<String, KnowledgeSection> parcalar = new LinkedHashMap<>();
    private final EmbeddingModel model;
    private final Path indeksDosyasi;
    private final Path ozetDosyasi;
    private final double esik;
    private final String icerikOzeti;
    private volatile SimpleVectorStore depo;

    public KnowledgeIndex(KnowledgeLoader loader, EmbeddingModel model, String modelName, Path indexFile,
                          double threshold) {
        for (KnowledgeSection parca : loader.load()) {
            parcalar.put(parca.docId() + "#" + parcalar.size(), parca);
        }
        this.model = model;
        this.indeksDosyasi = indexFile.toAbsolutePath();
        this.ozetDosyasi = indeksDosyasi.resolveSibling(indeksDosyasi.getFileName() + ".sha256");
        this.esik = threshold;
        // Kayıtların metin gösterimi bütün alanlarını içerir.
        this.icerikOzeti = sha256((modelName + '\n' + KnowledgeLoader.SPLIT_RULES + '\n' + parcalar)
                .getBytes(StandardCharsets.UTF_8));
    }

    /** İndeks hazır değilse dosyadan okur, olmazsa kurar. Aynı anda gelen istekler tek kurulumu bekler. */
    public void ensureReady() {
        hazirDepo();
    }

    /** Kategoriye uyan ve eşiği geçen en yakın parçalar, en yakını başta. */
    public List<KnowledgeSection> search(String query, InterviewCategory category) {
        SimpleVectorStore hazir = hazirDepo();
        if (parcalar.isEmpty()) {
            return List.of();
        }
        SearchRequest istek = SearchRequest.builder()
                .query(query)
                .topK(EN_COK_PARCA)
                .similarityThreshold(esik)
                .filterExpression(new FilterExpressionBuilder().eq(KATEGORI, category.name()).build())
                .build();
        try {
            return hazir.similaritySearch(istek).stream().map(belge -> parcalar.get(belge.getId())).toList();
        } catch (RuntimeException hata) {
            throw new CoachUnavailableException(hata);
        }
    }

    private SimpleVectorStore hazirDepo() {
        SimpleVectorStore hazir = depo;
        if (hazir != null) {
            return hazir;
        }
        synchronized (this) {
            if (depo == null) {
                SimpleVectorStore okunan = dosyadanOku();
                depo = okunan != null ? okunan : kur();
            }
            return depo;
        }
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
        List<Document> belgeler = new ArrayList<>();
        // Başlıklar da gömülür: bölüm metni konusunu her cümlede tekrar etmez.
        parcalar.forEach((id, parca) -> belgeler.add(new Document(id,
                parca.docTitle() + " - " + parca.section() + "\n" + parca.text(),
                Map.of(KATEGORI, parca.category().name()))));
        if (belgeler.isEmpty()) {
            return yeni;
        }
        long baslangic = System.nanoTime();
        try {
            yeni.add(belgeler);
        } catch (RuntimeException hata) {
            throw new CoachUnavailableException(hata);
        }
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
