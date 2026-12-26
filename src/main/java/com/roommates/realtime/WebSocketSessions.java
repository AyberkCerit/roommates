package com.roommates.realtime;

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.WebSocketMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.WebSocketHandlerDecorator;
import org.springframework.web.socket.handler.WebSocketHandlerDecoratorFactory;
import org.springframework.web.socket.handler.WebSocketSessionDecorator;

import com.roommates.common.event.AccountAccessEnded;
import com.roommates.common.event.MemberRemoved;
import com.roommates.common.event.RoomEvent;
import com.roommates.common.event.RoomEventType;

/**
 * Açık WebSocket bağlantılarının defteri. Erişimi biten bağlantıya hiçbir şey yazılmaz: giden her kare
 * buradaki süzgeçten geçer.
 *
 * <p>Erişim iki adımda biter. Commit'ten <em>önce</em> kişiye gönderim durdurulur: commit ile kapatma arasında
 * başka bir isteğin olayı yayınlanabilir. Commit'ten sonra bağlantıları kapatılır; geri alınırsa gönderim
 * yeniden açılır.
 */
@Component
public class WebSocketSessions implements WebSocketHandlerDecoratorFactory {
    private static final Logger logYazici = LoggerFactory.getLogger(WebSocketSessions.class);

    private final Clock saat;
    private final Map<String, Baglanti> baglantilar = new ConcurrentHashMap<>();
    // Erişimi şu an commit edilmekte olan kullanıcılar ve bunu yapan transaction sayısı.
    private final Map<Long, Integer> askidakiler = new ConcurrentHashMap<>();

    public WebSocketSessions(Clock saat) {
        this.saat = saat;
    }

    @Override
    public WebSocketHandler decorate(WebSocketHandler handler) {
        return new WebSocketHandlerDecorator(handler) {
            @Override
            public void afterConnectionEstablished(WebSocketSession session) throws Exception {
                Baglanti baglanti = new Baglanti(session);
                baglantilar.put(session.getId(), baglanti);
                super.afterConnectionEstablished(baglanti);
            }

            @Override
            public void afterConnectionClosed(WebSocketSession session, CloseStatus status) throws Exception {
                baglantilar.remove(session.getId());
                super.afterConnectionClosed(session, status);
            }
        };
    }

    /**
     * Bağlantıyı kullanıcıya bağlar ve token'ın süresi dolunca kapatır. Hesabın aktifliği bundan <em>sonra</em>
     * denetlenir: arada devre dışı bırakılan hesabın bağlantısı ya denetimde ya da {@link #closeForUser}'da
     * yakalanır.
     *
     * @return bağlantı kapanmışsa ya da zaten bir kimliği varsa {@code false}
     */
    boolean authenticate(String sessionId, Long userId, Instant expiresAt) {
        Baglanti baglanti = baglantilar.get(sessionId);
        if (baglanti == null || baglanti.userId != null) {
            return false;
        }
        baglanti.expiresAt = expiresAt;
        baglanti.userId = userId;
        long kalan = Duration.between(Instant.now(saat), expiresAt).toMillis();
        CompletableFuture.delayedExecutor(Math.max(kalan, 0), TimeUnit.MILLISECONDS, Thread::startVirtualThread)
                .execute(() -> {
                    if (baglantilar.get(sessionId) == baglanti) {
                        baglanti.end();
                    }
                });
        return true;
    }

    /** Kimliği doğrulanmış, erişimi bitmemiş bağlantı mı. */
    boolean isActive(String sessionId) {
        Baglanti baglanti = baglantilar.get(sessionId);
        return baglanti != null && baglanti.userId != null && !baglanti.ended
                && Instant.now(saat).isBefore(baglanti.expiresAt);
    }

    /** Kullanıcının bütün bağlantılarını kapatır; döndüğünde artık bir şey yazılmaz, soket arka planda kapanır. */
    public void closeForUser(Long userId) {
        for (Baglanti baglanti : baglantilar.values()) {
            if (userId.equals(baglanti.userId)) {
                baglanti.end();
            }
        }
    }

    // Yayından (RoomEventBroadcaster) önce çalışmalıdır; transaction'sız olayda sırayı bu belirler.
    @Order(Ordered.HIGHEST_PRECEDENCE)
    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT, fallbackExecution = true)
    public void memberRemoved(RoomEvent olay) {
        if (olay.type() == RoomEventType.MEMBER_REMOVED && olay.payload() instanceof MemberRemoved cikan) {
            endAccess(cikan.userId());
        }
    }

    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT, fallbackExecution = true)
    public void accountAccessEnded(AccountAccessEnded olay) {
        endAccess(olay.userId());
    }

    private void endAccess(Long userId) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            closeForUser(userId);
            return;
        }
        askidakiler.merge(userId, 1, Integer::sum);
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int durum) {
                // Sonucu bilinmeyen commit'te de kapatılır.
                if (durum != STATUS_ROLLED_BACK) {
                    closeForUser(userId);
                }
                askidakiler.computeIfPresent(userId, (id, sayi) -> sayi == 1 ? null : sayi - 1);
            }
        });
    }

    private final class Baglanti extends WebSocketSessionDecorator {
        private volatile Long userId;
        private volatile Instant expiresAt;
        private volatile boolean ended;

        private Baglanti(WebSocketSession session) {
            super(session);
        }

        @Override
        public void sendMessage(WebSocketMessage<?> message) throws IOException {
            Long kisi = userId;
            // Kimliği doğrulanmamış bağlantıya yalnız ERROR karesi gider.
            if (ended || kisi != null
                    && (askidakiler.containsKey(kisi) || !Instant.now(saat).isBefore(expiresAt))) {
                return;
            }
            super.sendMessage(message);
            if (silinenOdaninSonOlayi(message)) {
                end();
            }
        }

        // Silinen odanın abonesi olayı aldıktan sonra kapatılır. Karar yazma anında verilir: daha erken bir
        // noktada verilen karar, henüz yazılmamış olayı da düşürürdü. Metin değerlerinde tırnak kaçışlıdır,
        // bu dizi yalnız olayın türü olabilir.
        private boolean silinenOdaninSonOlayi(WebSocketMessage<?> message) {
            return message instanceof TextMessage metin
                    && metin.getPayload().contains("\"type\":\"ROOM_DELETED\"");
        }

        private void end() {
            if (ended) {
                return;
            }
            ended = true;
            // Yavaş istemcide kapatma, süren gönderimi bekleyebilir; isteği yapan beklemez.
            Thread.startVirtualThread(() -> {
                try {
                    getDelegate().close(CloseStatus.POLICY_VIOLATION);
                } catch (IOException | RuntimeException hata) {
                    logYazici.debug("WebSocket bağlantısı kapatılamadı: {}", hata.getClass().getSimpleName());
                }
            });
        }
    }
}
