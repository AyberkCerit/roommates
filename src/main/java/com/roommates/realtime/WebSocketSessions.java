package com.roommates.realtime;

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import jakarta.annotation.PreDestroy;
import jakarta.websocket.Session;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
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
import org.springframework.web.socket.adapter.NativeWebSocketSession;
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
 * başka bir isteğin olayı yayınlanabilir. Transaction bitince bağlantıları kapatılır.
 *
 * <p>Sınırlar ({@code roommates.realtime}) aşılırsa yeni gelen geri çevrilir, var olanlar kalır. Bir bağlantının
 * yeri, kapatılmasına karar verildiğinde değil, bağlantı bırakıldığında boşalır; sunucunun kapattığınınki
 * ({@code closing-hold}) kadar sonra.
 *
 * <p>Çevrimiçilik de buradan okunur: kişi, bağlantılarından birinin odanın olaylarına aboneliği sürdükçe
 * çevrimiçidir. Kapatma kararı verilen bağlantının abonelikleri hemen sona erer. Değişimler, oldukları sırayla
 * yayınlansın diye {@code varlikKilidi} altında bildirilir; bu kilit {@code kilit}'ten önce alınır.
 *
 * <p>DISCONNECT'ten sonra aracı oturumu unutur, soket ise açık kalır. Kapatması için istemciye kısa bir süre
 * tanınır: kendisi kapatırsa yeri hemen boşalır, kapatmazsa sunucu kapatır.
 */
@Component
public class WebSocketSessions implements WebSocketHandlerDecoratorFactory {
    static final String SINIR_DOLU = "Bağlantı sınırı aşıldı";
    private static final Logger logYazici = LoggerFactory.getLogger(WebSocketSessions.class);

    private static final Long SOKET_SURESI_MS = 5_000L;
    private static final Duration CIKIS_SURESI = Duration.ofSeconds(2);
    // Aracının tuttuğu ama odaya ait olmayan abonelik.
    private static final Long ODA_DEGIL = 0L;

    private final Clock saat;
    private final Duration kapananBekletme;
    private final Duration baglanmaSuresi;
    private final int enFazlaBaglanti;
    private final int enFazlaBekleyen;
    private final int enFazlaKullaniciBasina;
    private final int enFazlaAbonelik;
    private final Map<String, Baglanti> baglantilar = new ConcurrentHashMap<>();
    // Erişimi şu an commit edilmekte olan kullanıcılar ve bunu yapan transaction sayısı.
    private final Map<Long, Integer> askidakiler = new ConcurrentHashMap<>();
    // Süre dolumları. Havuz bean değildir (Boot'un zamanlayıcı ayarına karışmaz); iptal edilen görev hemen atılır.
    private final ScheduledThreadPoolExecutor zamanlayici =
            new ScheduledThreadPoolExecutor(1, Thread.ofPlatform().name("ws-timer").daemon().factory());
    // Sayaçları ve bağlantı durumunun değişimini korur: sınırlar aynı anda gelen bağlantılarda da aşılmaz.
    private final Object kilit = new Object();
    private final Map<Long, Integer> kullaniciSayilari = new HashMap<>();
    private int bekleyenSayisi;
    // Sayımdan çıkmış ama Tomcat'in henüz bırakmamış olabileceği soketler.
    private int kapananSayisi;
    // Bağlantıların oda aboneliklerini ve değişimlerin bildirilme sırasını korur.
    private final Object varlikKilidi = new Object();
    private final ApplicationEventPublisher olayYayinci;

    public WebSocketSessions(
            Clock saat,
            @Value("${roommates.realtime.connect-timeout}") Duration baglanmaSuresi,
            @Value("${roommates.realtime.max-connections}") int enFazlaBaglanti,
            @Value("${roommates.realtime.max-pending-connections}") int enFazlaBekleyen,
            @Value("${roommates.realtime.max-connections-per-user}") int enFazlaKullaniciBasina,
            @Value("${roommates.realtime.max-subscriptions}") int enFazlaAbonelik,
            @Value("${roommates.realtime.closing-hold}") Duration kapananBekletme,
            ApplicationEventPublisher olayYayinci) {
        this.olayYayinci = olayYayinci;
        this.saat = saat;
        this.kapananBekletme = kapananBekletme;
        this.baglanmaSuresi = baglanmaSuresi;
        this.enFazlaBaglanti = enFazlaBaglanti;
        this.enFazlaBekleyen = enFazlaBekleyen;
        this.enFazlaKullaniciBasina = enFazlaKullaniciBasina;
        this.enFazlaAbonelik = enFazlaAbonelik;
        zamanlayici.setRemoveOnCancelPolicy(true);
    }

    @PreDestroy
    void shutdown() {
        zamanlayici.shutdownNow();
    }

    @Override
    public WebSocketHandler decorate(WebSocketHandler handler) {
        return new WebSocketHandlerDecorator(handler) {
            // Sınır yüzünden alınmayan bağlantı alttaki işleyicilere hiç gösterilmez.
            @Override
            public void afterConnectionEstablished(WebSocketSession session) throws Exception {
                Baglanti baglanti = admit(session);
                if (baglanti == null) {
                    // 1013 yerine 1008: Tomcat'in WebSocket istemcisi 1013'ü protokol hatası sayar.
                    session.close(CloseStatus.POLICY_VIOLATION.withReason(SINIR_DOLU));
                    return;
                }
                shortenTomcatTimeouts(session);
                super.afterConnectionEstablished(baglanti);
            }

            @Override
            public void handleMessage(WebSocketSession session, WebSocketMessage<?> message) throws Exception {
                if (baglantilar.containsKey(session.getId())) {
                    super.handleMessage(session, message);
                }
            }

            @Override
            public void handleTransportError(WebSocketSession session, Throwable hata) throws Exception {
                if (baglantilar.containsKey(session.getId())) {
                    super.handleTransportError(session, hata);
                }
            }

            @Override
            public void afterConnectionClosed(WebSocketSession session, CloseStatus status) throws Exception {
                if (release(session.getId())) {
                    super.afterConnectionClosed(session, status);
                }
            }
        };
    }

    // Tomcat'in varsayılanları: kapanışa cevap vermeyen soket 30, yazılamayan kare 20 saniye tutulur.
    private static void shortenTomcatTimeouts(WebSocketSession session) {
        if (session instanceof NativeWebSocketSession sarmal) {
            Session yerel = sarmal.getNativeSession(Session.class);
            if (yerel != null) {
                yerel.getUserProperties().put("org.apache.tomcat.websocket.SESSION_CLOSE_TIMEOUT", SOKET_SURESI_MS);
                yerel.getUserProperties().put("org.apache.tomcat.websocket.BLOCKING_SEND_TIMEOUT", SOKET_SURESI_MS);
            }
        }
    }

    /** Yeni bağlantıya yer var mı: toplam ya da CONNECT'i bekleyen sınırı dolduysa yoktur. */
    boolean isFull() {
        synchronized (kilit) {
            return baglantilar.size() + kapananSayisi >= enFazlaBaglanti || bekleyenSayisi >= enFazlaBekleyen;
        }
    }

    /** @return sınır dolu olduğu için alınmadıysa {@code null} */
    private Baglanti admit(WebSocketSession session) {
        synchronized (kilit) {
            if (isFull()) {
                return null;
            }
            Baglanti baglanti = new Baglanti(session);
            baglantilar.put(session.getId(), baglanti);
            bekleyenSayisi++;
            baglanti.zamanlayici = closeAfter(session.getId(), baglanmaSuresi);
            return baglanti;
        }
    }

    /** Bağlantının tuttuğu her şeyi bırakır. */
    private boolean release(String sessionId) {
        synchronized (varlikKilidi) {
            Baglanti baglanti = remove(sessionId);
            if (baglanti == null) {
                return false;
            }
            endSubscriptions(baglanti);
            return true;
        }
    }

    private Baglanti remove(String sessionId) {
        synchronized (kilit) {
            Baglanti baglanti = baglantilar.remove(sessionId);
            if (baglanti == null) {
                return null;
            }
            if (!baglanti.accepted) {
                bekleyenSayisi--;
            }
            baglanti.zamanlayici.cancel(false);
            // Kapanışı sunucu başlattıysa Tomcat soketi, arabellekleriyle birlikte, istemci cevap verene ya da
            // süresi dolana kadar tutar; hangisi olduğu bildirilmez. Bu süre boyunca hem toplam hem kullanıcı
            // sınırından sayılır: yalnız toplamdan sayılsa bir üye ayrılıp yeniden katılarak toplamı doldururdu.
            Long userId = baglanti.userId;
            if (baglanti.sunucuKapatti && kapananBekletme.isPositive()) {
                kapananSayisi++;
                zamanlayici.schedule(() -> forgetClosed(userId), kapananBekletme.toMillis(), TimeUnit.MILLISECONDS);
            } else {
                freeUserPlace(userId);
            }
            return baglanti;
        }
    }

    private void forgetClosed(Long userId) {
        synchronized (kilit) {
            kapananSayisi--;
            freeUserPlace(userId);
        }
    }

    /** {@code kilit} altında; kimliği doğrulanmamış bağlantının ({@code null}) kullanıcı yeri yoktur. */
    private void freeUserPlace(Long userId) {
        if (userId != null) {
            kullaniciSayilari.computeIfPresent(userId, (id, sayi) -> sayi == 1 ? null : sayi - 1);
        }
    }

    // Görev yalnız bağlantının numarasını tutar; kapanan bağlantının belleği onu beklemez.
    private ScheduledFuture<?> closeAfter(String sessionId, Duration sure) {
        return zamanlayici.schedule(() -> close(sessionId), Math.max(sure.toMillis(), 0), TimeUnit.MILLISECONDS);
    }

    private void close(String sessionId) {
        Baglanti baglanti = baglantilar.get(sessionId);
        if (baglanti != null) {
            baglanti.end();
        }
    }

    /**
     * Bağlantıyı kullanıcıya bağlar. Hesabın aktifliği bundan <em>sonra</em> denetlenir: arada devre dışı
     * bırakılan hesabın bağlantısı ya denetimde ya da {@link #closeForUser}'da yakalanır. Denetim geçerse
     * {@link #accept} çağrılır.
     *
     * @throws StompRefusedException bağlantı kapanmışsa, zaten bir kimliği varsa ya da kullanıcının sınırı doluysa
     */
    void authenticate(String sessionId, Long userId, Instant expiresAt) {
        synchronized (kilit) {
            Baglanti baglanti = baglantilar.get(sessionId);
            if (baglanti == null || baglanti.ended || baglanti.userId != null) {
                throw new StompRefusedException(StompRefusedException.IZIN_YOK);
            }
            if (kullaniciSayilari.getOrDefault(userId, 0) >= enFazlaKullaniciBasina) {
                throw new StompRefusedException("Bu hesap için açık bağlantı sınırına ulaşıldı");
            }
            kullaniciSayilari.merge(userId, 1, Integer::sum);
            baglanti.expiresAt = expiresAt;
            baglanti.userId = userId;
        }
    }

    /** CONNECT kabul edildi: bağlanma süresinin yerini token'ın bitişi alır. */
    void accept(String sessionId) {
        synchronized (kilit) {
            Baglanti baglanti = baglantilar.get(sessionId);
            if (baglanti != null && !baglanti.accepted) {
                baglanti.accepted = true;
                bekleyenSayisi--;
                baglanti.zamanlayici.cancel(false);
                baglanti.zamanlayici = closeAfter(sessionId, Duration.between(Instant.now(saat), baglanti.expiresAt));
            }
        }
    }

    /** İstemci DISCONNECT gönderdi; aracı onu işlemeden önce çağrılır. */
    void disconnecting(String sessionId) {
        synchronized (kilit) {
            Baglanti baglanti = baglantilar.get(sessionId);
            if (baglanti != null && !baglanti.ended && !baglanti.cikti) {
                baglanti.cikti = true;
                baglanti.zamanlayici.cancel(false);
                baglanti.zamanlayici = closeAfter(sessionId, CIKIS_SURESI);
            }
        }
    }

    /** Aracı DISCONNECT'i işledi: soket henüz açık olsa da abonelik kalmadı. */
    void disconnected(String sessionId) {
        synchronized (varlikKilidi) {
            Baglanti baglanti = baglantilar.get(sessionId);
            if (baglanti != null) {
                endSubscriptions(baglanti);
            }
        }
    }

    /** DISCONNECT'ten sonra gelen kareler etkisizdir. */
    boolean hasDisconnected(String sessionId) {
        Baglanti baglanti = baglantilar.get(sessionId);
        return baglanti != null && baglanti.cikti;
    }

    /** Bağlantı henüz bırakılmadı mı; bırakıldıysa Spring aracıya DISCONNECT'i ya göndermiştir ya göndermektedir. */
    boolean isOpen(String sessionId) {
        return baglantilar.containsKey(sessionId);
    }

    /** @throws StompRefusedException bağlantının abonelik sınırı doluysa */
    void subscribe(String sessionId, String subscriptionId) {
        Baglanti baglanti = baglantilar.get(sessionId);
        if (baglanti == null) {
            return;
        }
        // Bir bağlantının kareleri sırayla işlenir.
        if (baglanti.abonelikler.size() >= enFazlaAbonelik && !baglanti.abonelikler.contains(subscriptionId)) {
            throw new StompRefusedException("Bağlantının abonelik sınırına ulaşıldı");
        }
        baglanti.abonelikler.add(subscriptionId);
    }

    /**
     * Aracı aboneliği kaydettikten sonra çağrılır; {@code roomId} odanın olayları değilse {@code null}. Aracı gibi,
     * aynı id'li ikinci aboneliği yok sayar.
     */
    void subscribed(String sessionId, String subscriptionId, Long roomId) {
        synchronized (varlikKilidi) {
            Baglanti baglanti = baglantilar.get(sessionId);
            if (baglanti == null || baglanti.ended || baglanti.bitti || baglanti.userId == null) {
                return;
            }
            boolean cevrimiciydi = roomId != null && isOnline(roomId, baglanti.userId);
            if (baglanti.odalar.putIfAbsent(subscriptionId, roomId == null ? ODA_DEGIL : roomId) == null
                    && roomId != null && !cevrimiciydi) {
                olayYayinci.publishEvent(new PresenceChange(roomId, baglanti.userId, true));
            }
        }
    }

    void unsubscribe(String sessionId, String subscriptionId) {
        synchronized (varlikKilidi) {
            Baglanti baglanti = baglantilar.get(sessionId);
            if (baglanti != null) {
                baglanti.abonelikler.remove(subscriptionId);
                Long roomId = baglanti.odalar.remove(subscriptionId);
                if (roomId != null) {
                    publishIfOffline(roomId, baglanti.userId);
                }
            }
        }
    }

    /** Odada çevrimiçi olan kullanıcılar, artan sırada. */
    Set<Long> onlineUserIds(Long roomId) {
        synchronized (varlikKilidi) {
            Set<Long> kullanicilar = new TreeSet<>();
            for (Baglanti baglanti : baglantilar.values()) {
                if (baglanti.odalar.containsValue(roomId)) {
                    kullanicilar.add(baglanti.userId);
                }
            }
            return kullanicilar;
        }
    }

    // Silinen odanın abonelikleri sessizce biter: ondan geriye kimseye olay gitmez.
    @Order(Ordered.HIGHEST_PRECEDENCE)
    @TransactionalEventListener(fallbackExecution = true)
    public void roomDeleted(RoomEvent olay) {
        if (olay.type() == RoomEventType.ROOM_DELETED) {
            synchronized (varlikKilidi) {
                for (Baglanti baglanti : baglantilar.values()) {
                    baglanti.odalar.replaceAll((abonelik, oda) -> oda.equals(olay.roomId()) ? ODA_DEGIL : oda);
                }
            }
        }
    }

    private void endSubscriptions(Baglanti baglanti) {
        synchronized (varlikKilidi) {
            baglanti.bitti = true;
            Set<Long> odalar = new HashSet<>(baglanti.odalar.values());
            baglanti.odalar.clear();
            odalar.forEach(roomId -> publishIfOffline(roomId, baglanti.userId));
        }
    }

    private void publishIfOffline(Long roomId, Long userId) {
        if (!ODA_DEGIL.equals(roomId) && !isOnline(roomId, userId)) {
            olayYayinci.publishEvent(new PresenceChange(roomId, userId, false));
        }
    }

    private boolean isOnline(Long roomId, Long userId) {
        return baglantilar.values().stream()
                .anyMatch(baglanti -> userId.equals(baglanti.userId) && baglanti.odalar.containsValue(roomId));
    }

    int connectionCount() {
        return baglantilar.size();
    }

    int timerCount() {
        return zamanlayici.getQueue().size();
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
                // Geri alınsa da kapatılır: bekletme sırasında düşen olaylar sessizce kaybolmasın; istemci
                // yeniden bağlanıp durumu okur.
                closeForUser(userId);
                askidakiler.computeIfPresent(userId, (id, sayi) -> sayi == 1 ? null : sayi - 1);
            }
        });
    }

    private final class Baglanti extends WebSocketSessionDecorator {
        private volatile Long userId;
        private volatile Instant expiresAt;
        private volatile boolean ended;
        private volatile boolean sunucuKapatti;
        private volatile boolean cikti;
        private final Set<String> abonelikler = ConcurrentHashMap.newKeySet();
        // Aracıdaki abonelikler (id -> oda) ve bittikleri bilgisi; varlikKilidi altında.
        private final Map<String, Long> odalar = new HashMap<>();
        private boolean bitti;
        // Aşağıdakiler kilit altında değişir.
        private boolean accepted;
        private ScheduledFuture<?> zamanlayici;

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

        // Spring'in (ERROR karesinden sonra, gönderim sınırında) ve bu defterin bütün kapatmaları buradan geçer.
        @Override
        public void close() throws IOException {
            sunucuKapatti = true;
            endSubscriptions(this);
            super.close();
        }

        @Override
        public void close(CloseStatus status) throws IOException {
            // Makbuzsuz DISCONNECT'e Spring ERROR karesi yazıp bu kodla hemen kapatır; istemciye tanınan süre
            // beklenir. Defterin kendi kapatmaları ({@code ended}) beklemez.
            if (cikti && !ended && CloseStatus.PROTOCOL_ERROR.equalsCode(status)) {
                return;
            }
            sunucuKapatti = true;
            endSubscriptions(this);
            super.close(status);
        }

        private void end() {
            synchronized (kilit) {
                if (ended) {
                    return;
                }
                ended = true;
            }
            endSubscriptions(this);
            // Yavaş istemcide kapatma, süren gönderimi bekleyebilir; isteği yapan beklemez.
            Thread.startVirtualThread(() -> {
                try {
                    close(cikti ? CloseStatus.NORMAL : CloseStatus.POLICY_VIOLATION);
                } catch (IOException | RuntimeException hata) {
                    logYazici.debug("WebSocket bağlantısı kapatılamadı: {}", hata.getClass().getSimpleName());
                }
            });
        }
    }
}
