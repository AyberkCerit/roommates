package com.roommates.coach;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import tools.jackson.databind.json.JsonMapper;

/** Ollama'nın sohbet ucunun yerine geçen gerçek bir HTTP sunucusu; istekleri saklar, davranışı test belirler. */
class FakeOllama {
    private final HttpServer sunucu;
    private final List<String> istekler = new CopyOnWriteArrayList<>();
    private volatile Behaviour davranis;

    interface Behaviour {
        void answer(HttpExchange exchange) throws IOException;
    }

    FakeOllama() {
        try {
            sunucu = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        } catch (IOException hata) {
            throw new UncheckedIOException(hata);
        }
        sunucu.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        sunucu.createContext("/api/chat", degisim -> {
            istekler.add(new String(degisim.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            davranis.answer(degisim);
        });
        sunucu.start();
    }

    String url() {
        return "http://127.0.0.1:" + sunucu.getAddress().getPort();
    }

    void behaves(Behaviour yeni) {
        istekler.clear();
        davranis = yeni;
    }

    /** Gelen isteklerin gövdeleri, geldikleri sırayla. */
    List<String> requests() {
        return List.copyOf(istekler);
    }

    /** Modelin yazdığı metni Ollama'nın cevap biçimiyle döndürür: 100 istem, 40 cevap token'ı. */
    static void content(HttpExchange degisim, String metin) throws IOException {
        send(degisim, 200, JsonMapper.shared().writeValueAsString(Map.of(
                "model", "qwen3.5:4b",
                "created_at", "2026-12-25T00:00:00Z",
                "message", Map.of("role", "assistant", "content", metin),
                "done", true,
                "done_reason", "stop",
                "prompt_eval_count", 100,
                "eval_count", 40)));
    }

    static void send(HttpExchange degisim, int durum, String govde) throws IOException {
        byte[] baytlar = govde.getBytes(StandardCharsets.UTF_8);
        degisim.getResponseHeaders().set("Content-Type", "application/json");
        degisim.sendResponseHeaders(durum, baytlar.length);
        try (var cikis = degisim.getResponseBody()) {
            cikis.write(baytlar);
        }
    }
}
