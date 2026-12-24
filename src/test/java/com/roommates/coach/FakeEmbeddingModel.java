package com.roommates.coach;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;

/** Metinde hangi anahtar kelimelerin geçtiğini vektöre çevirir; Ollama gerekmez. */
class FakeEmbeddingModel implements EmbeddingModel {
    private static final List<String> KELIMELER = List.of("hashmap", "ekip", "anlaşmazlık", "transaction", "yemek",
            "sualtı");

    private final AtomicInteger parcaSayaci = new AtomicInteger();
    private volatile boolean kapali;
    private volatile long gecikme;

    private final AtomicInteger denemeSayaci = new AtomicInteger();
    private volatile CountDownLatch girildi = new CountDownLatch(0);
    private volatile CountDownLatch birak = new CountDownLatch(0);

    /** Vektör isteklerini {@code serbest} açılana kadar tutar; dönen mandal ilk istek gelince açılır. */
    CountDownLatch blockUntil(CountDownLatch serbest) {
        birak = serbest;
        girildi = new CountDownLatch(1);
        return girildi;
    }

    /** Başarısız olanlar dahil modele yapılan istek sayısı. */
    int attempts() {
        return denemeSayaci.get();
    }

    int embeddedDocuments() {
        return parcaSayaci.get();
    }

    void unreachable(boolean deger) {
        kapali = deger;
    }

    void delayMillis(long deger) {
        gecikme = deger;
    }

    @Override
    public float[] embed(Document belge) {
        var vektor = vektor(belge.getText());
        parcaSayaci.incrementAndGet();
        return vektor;
    }

    @Override
    public EmbeddingResponse call(EmbeddingRequest istek) {
        var sonuc = new ArrayList<Embedding>();
        for (String metin : istek.getInstructions()) {
            sonuc.add(new Embedding(vektor(metin), sonuc.size()));
        }
        return new EmbeddingResponse(sonuc);
    }

    @Override
    public int dimensions() {
        return KELIMELER.size() + 1;
    }

    private float[] vektor(String metin) {
        denemeSayaci.incrementAndGet();
        girildi.countDown();
        try {
            birak.await();
        } catch (InterruptedException hata) {
            throw new IllegalStateException(hata);
        }
        if (kapali) {
            throw new IllegalStateException("bağlantı yok");
        }
        try {
            Thread.sleep(gecikme);
        } catch (InterruptedException hata) {
            throw new IllegalStateException(hata);
        }
        var kucuk = metin.toLowerCase(Locale.ROOT);
        var vektor = new float[dimensions()];
        boolean bulundu = false;
        for (int i = 0; i < KELIMELER.size(); i++) {
            if (kucuk.contains(KELIMELER.get(i))) {
                vektor[i] = 1;
                bulundu = true;
            }
        }
        // Hiçbir anahtar kelime yoksa metin ötekilere dik bir yöne düşer.
        vektor[KELIMELER.size()] = bulundu ? 0 : 1;
        return vektor;
    }
}
