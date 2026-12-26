package com.roommates.realtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import jakarta.websocket.ContainerProvider;
import jakarta.websocket.WebSocketContainer;

import org.springframework.messaging.converter.SimpleMessageConverter;
import org.springframework.messaging.simp.stomp.StompFrameHandler;
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.messaging.simp.stomp.StompSession;
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;

/** Testlerin gerçek STOMP istemcisi: gelen kareleri, ERROR karelerini ve bağlantının kapanışını toplar. */
public final class RealtimeClient implements AutoCloseable {
    static final long BEKLEME_SANIYE = 10;

    private final WebSocketStompClient istemci;
    private final String adres;
    private final List<Connection> baglantilar = new ArrayList<>();

    public RealtimeClient(int port) {
        WebSocketContainer kap = ContainerProvider.getWebSocketContainer();
        kap.setDefaultMaxTextMessageBufferSize(1024 * 1024);
        istemci = new WebSocketStompClient(new StandardWebSocketClient(kap));
        istemci.setMessageConverter(new SimpleMessageConverter());
        istemci.setInboundMessageSizeLimit(1024 * 1024);
        adres = "ws://localhost:" + port + "/ws";
    }

    /** CONNECT gönderir; {@code authorization} {@code null} ise başlıksız. Sonucu beklemez. */
    public Connection open(String authorization) {
        return open(authorization, new WebSocketHttpHeaders(), adres);
    }

    Connection open(String authorization, WebSocketHttpHeaders elSikisma, String url) {
        Connection baglanti = new Connection();
        StompHeaders baslik = new StompHeaders();
        if (authorization != null) {
            baslik.add("Authorization", authorization);
        }
        baglanti.oturum = istemci.connectAsync(url, elSikisma, baslik, baglanti);
        baglantilar.add(baglanti);
        return baglanti;
    }

    /** Kabul edilmiş bağlantı. */
    public Connection connect(String authorization) {
        Connection baglanti = open(authorization);
        baglanti.awaitConnected();
        letTheServerFinishWriting();
        return baglanti;
    }

    /**
     * Sunucunun bir kareyi yazan iş parçacığı bitmeden gelen karenin reddinde Spring ERROR karesini düşürür,
     * bağlantıyı yine kapatır ({@code ConcurrentWebSocketSessionDecorator}). İstemci kareyi, yazan iş parçacığı
     * henüz bitmeden alabilir; reddi bekleyen testler bu yüzden bir an durur.
     */
    public static void letTheServerFinishWriting() {
        try {
            Thread.sleep(50);
        } catch (InterruptedException kesildi) {
            Thread.currentThread().interrupt();
            throw new AssertionError(kesildi);
        }
    }

    String url() {
        return adres;
    }

    @Override
    public void close() {
        for (Connection baglanti : baglantilar) {
            baglanti.disconnect();
        }
        istemci.stop();
    }

    public static final class Connection extends StompSessionHandlerAdapter {
        private CompletableFuture<StompSession> oturum;
        public final BlockingQueue<String> errors = new LinkedBlockingQueue<>();
        final CompletableFuture<Void> closed = new CompletableFuture<>();

        public StompSession awaitConnected() {
            try {
                return oturum.get(BEKLEME_SANIYE, TimeUnit.SECONDS);
            } catch (Exception hata) {
                throw new AssertionError("Bağlanılamadı: " + errors, hata);
            }
        }

        /** Sunucunun ERROR karesindeki metin. */
        public String awaitError() {
            String hata = poll(errors);
            assertThat(hata).as("ERROR karesi").isNotNull();
            return hata;
        }

        public void awaitClosed() {
            try {
                closed.get(BEKLEME_SANIYE, TimeUnit.SECONDS);
            } catch (Exception hata) {
                throw new AssertionError("Bağlantı kapanmadı", hata);
            }
        }

        public boolean isOpen() {
            return awaitConnected().isConnected() && !closed.isDone();
        }

        /** Gelen gövdeler sırayla kuyruğa yazılır. */
        public BlockingQueue<String> subscribe(String destination) {
            return subscribe(destination, new LinkedBlockingQueue<>());
        }

        private BlockingQueue<String> subscribe(String destination, BlockingQueue<String> gelenler) {
            awaitConnected().subscribe(destination, new StompFrameHandler() {
                @Override
                public Type getPayloadType(StompHeaders basliklar) {
                    return byte[].class;
                }

                @Override
                public void handleFrame(StompHeaders basliklar, Object govde) {
                    gelenler.add(new String((byte[]) govde, StandardCharsets.UTF_8));
                }
            });
            return gelenler;
        }

        /**
         * Odanın olaylarını dinlemeye başlar ve durum cevabını bekler: sunucu kareleri sırayla işlediği için
         * cevap geldiğinde olay aboneliği de kayıtlıdır (istemcilerin izleyeceği sıra da budur). Çevrimiçilik
         * olayları kuyruğa girmez: onları {@code PresenceIT} dinler.
         */
        public BlockingQueue<String> join(Long roomId) {
            BlockingQueue<String> olaylar = subscribe("/topic/rooms/" + roomId + "/events",
                    new LinkedBlockingQueue<>() {
                        @Override
                        public boolean add(String olay) {
                            return !olay.startsWith("{\"type\":\"PRESENCE_CHANGED\"") && super.add(olay);
                        }
                    });
            awaitState(roomId);
            return olaylar;
        }

        public String awaitState(Long roomId) {
            String durum = poll(subscribe("/app/rooms/" + roomId + "/state"));
            assertThat(durum).as("durum cevabı, hatalar: %s", errors).isNotNull();
            letTheServerFinishWriting();
            return durum;
        }

        void disconnect() {
            if (oturum.isDone() && !oturum.isCompletedExceptionally() && oturum.join().isConnected()) {
                try {
                    oturum.join().disconnect();
                } catch (RuntimeException kapanmis) {
                    // Sunucu bu arada kapatmış.
                }
            }
        }

        @Override
        public Type getPayloadType(StompHeaders basliklar) {
            return byte[].class;
        }

        @Override
        public void handleFrame(StompHeaders basliklar, Object govde) {
            errors.add(String.valueOf(basliklar.getFirst("message")));
        }

        @Override
        public void handleTransportError(StompSession session, Throwable hata) {
            closed.complete(null);
        }
    }

    public static String poll(BlockingQueue<String> kuyruk) {
        try {
            return kuyruk.poll(BEKLEME_SANIYE, TimeUnit.SECONDS);
        } catch (InterruptedException kesildi) {
            Thread.currentThread().interrupt();
            throw new AssertionError(kesildi);
        }
    }
}
