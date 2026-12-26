package com.roommates.realtime;

import java.net.URI;
import java.time.Instant;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.handler.TextWebSocketHandler;

/** Kurallara uymayan istemci: kareleri elle yazar. */
final class RawSocket extends TextWebSocketHandler implements AutoCloseable {
    final BlockingQueue<String> frames = new LinkedBlockingQueue<>();
    final CompletableFuture<CloseStatus> closed = new CompletableFuture<>();
    private final WebSocketSession oturum;

    RawSocket(String url) {
        try {
            oturum = new StandardWebSocketClient()
                    .execute(this, new WebSocketHttpHeaders(), URI.create(url))
                    .get(RealtimeClient.BEKLEME_SANIYE, TimeUnit.SECONDS);
        } catch (Exception hata) {
            throw new AssertionError(hata);
        }
    }

    /** {@code satirlar}: komut ve başlıklar; gövde yok. */
    void send(String... satirlar) {
        sendWithBody("", satirlar);
    }

    void sendWithBody(String govde, String... satirlar) {
        try {
            oturum.sendMessage(new TextMessage(String.join("\n", satirlar) + "\n\n" + govde + "\0"));
        } catch (Exception hata) {
            // Sunucu kapatmışsa testin beklediği sonuç kapanıştan okunur. Kapanış bildirimi yazma hatasından
            // biraz sonra gelebilir.
            try {
                closed.get(RealtimeClient.BEKLEME_SANIYE, TimeUnit.SECONDS);
            } catch (Exception acikKalmis) {
                throw new AssertionError(hata);
            }
        }
    }

    void connect(String authorization) {
        send("CONNECT", "accept-version:1.2", "Authorization:" + authorization);
    }

    String awaitFrame() {
        String kare = RealtimeClient.poll(frames);
        RealtimeClient.letTheServerFinishWriting();
        return kare;
    }

    /** İlk kare; bağlantı kare gelmeden kapanırsa boş metin. */
    String awaitFrameOrClose() {
        Instant son = Instant.now().plusSeconds(RealtimeClient.BEKLEME_SANIYE);
        while (frames.isEmpty() && !closed.isDone() && Instant.now().isBefore(son)) {
            Thread.onSpinWait();
        }
        return frames.isEmpty() ? "" : frames.peek();
    }

    void awaitClosed() {
        try {
            closed.get(RealtimeClient.BEKLEME_SANIYE, TimeUnit.SECONDS);
        } catch (Exception hata) {
            throw new AssertionError("Bağlantı kapanmadı", hata);
        }
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) {
        frames.add(message.getPayload());
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        closed.complete(status);
    }

    @Override
    public void close() {
        try {
            oturum.close();
        } catch (Exception kapanmis) {
            // Zaten kapalı.
        }
    }
}
