package com.roommates.coach;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.ai.document.Document;
import org.springframework.ai.transformer.splitter.TokenTextSplitter;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

import com.roommates.interview.InterviewCategory;

/**
 * Bilgi notlarını okur; her {@code ##} bölümü bir parçadır. Notlar kendi içeriğimizdir: biçim hatası
 * sessizce geçilmez, dosya adını söyleyen bir {@link IllegalStateException} ile açılışı durdurur.
 */
public class KnowledgeLoader {
    private static final int PARCA_TOKEN_SINIRI = 800;
    /** İndeksin özetine girer: bölme kuralı değişirse indeks yeniden kurulur. */
    static final String SPLIT_RULES = "bolum+token:" + PARCA_TOKEN_SINIRI;

    private static final Set<String> ANAHTARLAR = Set.of("id", "title", "category", "license", "origin");

    private final String desen;
    private final TokenTextSplitter bolucu = TokenTextSplitter.builder().withChunkSize(PARCA_TOKEN_SINIRI).build();

    public KnowledgeLoader(String desen) {
        this.desen = desen;
    }

    public List<KnowledgeSection> load() {
        try {
            Resource[] dosyalar = new PathMatchingResourcePatternResolver().getResources(desen);
            Arrays.sort(dosyalar, Comparator.comparing(Resource::getFilename));
            List<KnowledgeSection> parcalar = new ArrayList<>();
            for (Resource dosya : dosyalar) {
                parcalar.addAll(notuOku(dosya.getFilename(), dosya.getContentAsString(StandardCharsets.UTF_8)));
            }
            return List.copyOf(parcalar);
        } catch (FileNotFoundException klasorYok) {
            return List.of();
        } catch (IOException hata) {
            throw new UncheckedIOException("Bilgi notları okunamadı: " + desen, hata);
        }
    }

    private List<KnowledgeSection> notuOku(String dosyaAdi, String icerik) {
        List<String> satirlar = icerik.lines().toList();
        if (satirlar.isEmpty() || !satirlar.getFirst().equals("---")) {
            throw hata(dosyaAdi, "dosya '---' ile başlamalı");
        }
        Map<String, String> bilgiler = new HashMap<>();
        int sira = 1;
        for (; sira < satirlar.size() && !satirlar.get(sira).equals("---"); sira++) {
            String[] cift = satirlar.get(sira).split(":", 2);
            if (cift.length != 2 || !ANAHTARLAR.contains(cift[0]) || cift[1].isBlank()
                    || bilgiler.put(cift[0], cift[1].strip()) != null) {
                throw hata(dosyaAdi, "front matter'ın " + (sira + 1) + ". satırı geçersiz");
            }
        }
        if (sira == satirlar.size()) {
            throw hata(dosyaAdi, "front matter '---' ile kapanmalı");
        }
        if (bilgiler.size() != ANAHTARLAR.size()) {
            throw hata(dosyaAdi, "front matter anahtarları eksik; gerekenler: " + ANAHTARLAR);
        }
        String id = bilgiler.get("id");
        if (!dosyaAdi.equals(id + ".md")) {
            throw hata(dosyaAdi, "id dosya adıyla aynı olmalı");
        }
        InterviewCategory kategori = Arrays.stream(InterviewCategory.values())
                .filter(k -> k.name().equals(bilgiler.get("category")))
                .findFirst()
                .orElseThrow(() -> hata(dosyaAdi, "bilinmeyen category"));
        return bolumleriOku(dosyaAdi, id, bilgiler.get("title"), kategori,
                satirlar.subList(sira + 1, satirlar.size()));
    }

    private List<KnowledgeSection> bolumleriOku(String dosyaAdi, String id, String baslik,
                                                InterviewCategory kategori, List<String> satirlar) {
        Map<String, StringBuilder> bolumler = new LinkedHashMap<>();
        StringBuilder govde = null;
        boolean kodBlogu = false;
        for (String satir : satirlar) {
            if (satir.stripLeading().startsWith("```")) {
                kodBlogu = !kodBlogu;
            }
            if (!kodBlogu && satir.startsWith("## ")) {
                govde = new StringBuilder();
                if (bolumler.put(satir.substring(3).strip(), govde) != null) {
                    throw hata(dosyaAdi, "aynı bölüm başlığı iki kez geçiyor");
                }
            } else if (govde != null) {
                govde.append(satir).append('\n');
            } else if (!satir.isBlank() && !satir.equals("# " + baslik)) {
                throw hata(dosyaAdi, "ilk bölümden önce yalnız '# " + baslik + "' başlığı olabilir");
            }
        }
        if (kodBlogu) {
            throw hata(dosyaAdi, "kod bloğu kapanmamış");
        }
        if (bolumler.isEmpty()) {
            throw hata(dosyaAdi, "hiç '## ' bölümü yok");
        }

        List<KnowledgeSection> parcalar = new ArrayList<>();
        bolumler.forEach((bolum, metin) -> {
            String temiz = metin.toString().strip();
            if (bolum.isEmpty() || temiz.isEmpty()) {
                throw hata(dosyaAdi, "boş bölüm var");
            }
            for (Document dilim : bolucu.split(new Document(temiz))) {
                parcalar.add(new KnowledgeSection(id, baslik, bolum, kategori, dilim.getText()));
            }
        });
        return parcalar;
    }

    private static IllegalStateException hata(String dosyaAdi, String neden) {
        return new IllegalStateException("Bilgi notu " + dosyaAdi + " geçersiz: " + neden + ".");
    }
}
