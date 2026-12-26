package com.roommates.realtime;

import static com.roommates.realtime.RealtimeClient.poll;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.http.HttpMethod.DELETE;
import static org.springframework.http.HttpMethod.PATCH;
import static org.springframework.http.HttpMethod.POST;
import static org.springframework.http.HttpMethod.PUT;

import java.io.OutputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;

import com.jayway.jsonpath.JsonPath;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.slf4j.LoggerFactory;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.messaging.support.ExecutorSubscribableChannel;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.socket.WebSocketHttpHeaders;

import com.roommates.common.event.AccountAccessEnded;
import com.roommates.common.event.MemberRemoved;
import com.roommates.common.event.RoomEvent;
import com.roommates.common.event.RoomEventType;
import com.roommates.realtime.RealtimeClient.Connection;
import com.roommates.room.RoomRole;
import com.roommates.room.RoomType;
import com.roommates.room.RoomVisibility;
import com.roommates.support.AbstractIT;
import com.roommates.support.TestUsers;
import com.roommates.support.TestUsers.TestUser;

/** Oda olayları gerçek portta, gerçek STOMP istemcisiyle. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(RealtimeIT.ScheduledProbeConfig.class)
class RealtimeIT extends AbstractIT {
    private static final String UYE_DEGIL = "Bu işlemi yalnız oda üyeleri yapabilir";
    private static final String REDDEDILDI = "Bu işleme izin verilmiyor";
    // Spring CONNECT'siz ve ikinci CONNECT'li kareyi kesicilerden önce kendisi reddeder.
    private static final String ISLENEMEDI = "İstek işlenemedi";

    private ApplicationContext baglam;
    private ApplicationEventPublisher yayinci;
    private TransactionTemplate islem;
    private RealtimeClient istemci;

    private TestUser sahip;
    private TestUser uye;
    private Long oda;

    @BeforeEach
    void hazirla(ApplicationContext baglam, @LocalServerPort int port) {
        this.baglam = baglam;
        yayinci = baglam;
        islem = new TransactionTemplate(baglam.getBean(PlatformTransactionManager.class));
        istemci = new RealtimeClient(port);
        sahip = users.create();
        uye = users.create();
        oda = oda(RoomType.STUDY, RoomVisibility.PRIVATE);
        rooms.addMember(oda, uye, RoomRole.MEMBER);
    }

    @AfterEach
    void kapat() {
        istemci.close();
    }

    // --- Bağlantı ---

    @Test
    void connect_withoutToken_isRefused() {
        Connection baglanti = istemci.open(null);

        assertThat(baglanti.awaitError()).isEqualTo("Kimlik doğrulaması gerekli");
        baglanti.awaitClosed();
    }

    @ParameterizedTest
    @ValueSource(strings = {"Bearer bozuk", "Bearer a.b.c", "Basic dXNlcjpwYXNz", "Bearer "})
    void connect_withBrokenToken_isRefused(String baslik) {
        Connection baglanti = istemci.open(baslik);

        assertThat(baglanti.awaitError())
                .isIn("Token geçersiz veya süresi dolmuş", "Kimlik doğrulaması gerekli");
        baglanti.awaitClosed();
    }

    @Test
    void connect_withExpiredToken_isRefused() {
        Connection baglanti = istemci.open(token(sahip.id(), Instant.now().minusSeconds(1)));

        assertThat(baglanti.awaitError()).isEqualTo("Token geçersiz veya süresi dolmuş");
        baglanti.awaitClosed();
    }

    @Test
    void connect_ofDisabledAccount_isRefused() {
        TestUser yonetici = users.admin();
        assertThat(send(PATCH, yonetici, "/api/users/" + uye.id(), "{\"enabled\":false}")).hasStatusOk();

        Connection baglanti = istemci.open(uye.bearer());

        assertThat(baglanti.awaitError()).isEqualTo("Token geçersiz veya süresi dolmuş");
        baglanti.awaitClosed();
    }

    @Test
    void connect_ofDeletedAccount_isRefused() {
        hesabiSil(uye);

        Connection baglanti = istemci.open(uye.bearer());

        assertThat(baglanti.awaitError()).isEqualTo("Token geçersiz veya süresi dolmuş");
        baglanti.awaitClosed();
    }

    @Test
    void connection_endsWhenTheTokenExpires() {
        Connection baglanti = istemci.connect(token(uye.id(), Instant.now().plusSeconds(3)));
        BlockingQueue<String> olaylar = baglanti.join(oda);

        baglanti.awaitClosed();
        mesajYaz(sahip, oda, "süre sonrası");

        assertThat(olaylar).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"SUBSCRIBE", "SEND", "UNSUBSCRIBE", "BEGIN"})
    void anyFrameBeforeConnect_isRefused(String komut) {
        try (RawSocket soket = new RawSocket(istemci.url())) {
            soket.send(komut, "id:1", "transaction:t", "destination:/topic/rooms/" + oda + "/events");

            assertThat(soket.awaitFrame()).startsWith("ERROR").contains("message:" + ISLENEMEDI);
            soket.awaitClosed();
        }
    }

    @Test
    void secondConnect_isRefused() {
        try (RawSocket soket = new RawSocket(istemci.url())) {
            soket.connect(uye.bearer());
            assertThat(soket.awaitFrame()).startsWith("CONNECTED");

            soket.connect(sahip.bearer());

            assertThat(soket.awaitFrame()).startsWith("ERROR").contains("message:" + ISLENEMEDI);
            soket.awaitClosed();
        }
    }

    @Test
    void frameLargerThan8Kb_closesTheConnection() {
        try (RawSocket soket = new RawSocket(istemci.url())) {
            soket.connect(uye.bearer());
            assertThat(soket.awaitFrame()).startsWith("CONNECTED");

            soket.sendWithBody("x".repeat(9000), "SEND", "destination:/app/rooms/" + oda + "/state");

            soket.awaitClosed();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"SUBSCRIBE", "UNSUBSCRIBE"})
    void subscriptionFrameWithoutId_isRefused_andNoHeaderIsLogged(String komut) {
        Logger kok = (Logger) LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
        ListAppender<ILoggingEvent> kayitlar = new ListAppender<>();
        kayitlar.start();
        kok.addAppender(kayitlar);
        try (RawSocket soket = new RawSocket(istemci.url())) {
            soket.connect(uye.bearer());
            assertThat(soket.awaitFrame()).startsWith("CONNECTED");

            soket.send(komut, "destination:/topic/rooms/" + oda + "/events", "Authorization:" + uye.bearer(),
                    "x-gizli:baslik-58201");

            assertThat(soket.awaitFrame()).startsWith("ERROR").contains("message:Abonelik için id başlığı gerekli");
            soket.awaitClosed();
        } finally {
            kok.detachAppender(kayitlar);
        }
        assertThat(List.copyOf(kayitlar.list)).extracting(ILoggingEvent::getFormattedMessage)
                .noneMatch(satir -> satir.contains(uye.bearer()) || satir.contains("baslik-58201"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"SEND", "ACK", "NACK", "BEGIN", "COMMIT", "ABORT", "SUBSCRIBE", "DISCONNECT", "CONNECT"})
    void headersOfOtherFrames_areNotLoggedEither(String komut) {
        Logger kok = (Logger) LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
        Level eski = kok.getLevel();
        ListAppender<ILoggingEvent> kayitlar = new ListAppender<>();
        kayitlar.start();
        kok.addAppender(kayitlar);
        kok.setLevel(Level.DEBUG);
        try (RawSocket soket = new RawSocket(istemci.url())) {
            soket.connect(uye.bearer());
            assertThat(soket.awaitFrame()).startsWith("CONNECTED");

            // Başlıklar bilerek eksik (hedef, id); DISCONNECT dışındakiler reddedilir.
            soket.send(komut, "id:1", "Authorization:" + uye.bearer(), "x-gizli:baslik-58201");

            if (komut.equals("DISCONNECT")) {
                // Cevabı yoktur; aynı bağlantının kareleri sırayla işlendiğinden kapanışta işlenmiş olur.
                soket.close();
                soket.awaitClosed();
            } else {
                assertThat(soket.awaitFrame()).startsWith("ERROR");
            }
        } finally {
            kok.setLevel(eski);
            kok.detachAppender(kayitlar);
        }
        assertThat(List.copyOf(kayitlar.list)).extracting(ILoggingEvent::getFormattedMessage)
                .noneMatch(satir -> satir.contains(uye.bearer()) || satir.contains("baslik-58201"));
    }

    @Test
    void unsupportedStompVersion_isAnsweredWithAnError() {
        try (RawSocket soket = new RawSocket(istemci.url())) {
            soket.send("CONNECT", "accept-version:9.9", "Authorization:" + uye.bearer());

            assertThat(soket.awaitFrame()).startsWith("ERROR").contains("message:Desteklenmeyen STOMP sürümü");
            soket.awaitClosed();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"1.0", "1.1", "1.2", "1.1,9.9"})
    void supportedStompVersions_areAccepted(String surum) {
        try (RawSocket soket = new RawSocket(istemci.url())) {
            soket.send("CONNECT", "accept-version:" + surum, "Authorization:" + uye.bearer());

            assertThat(soket.awaitFrame()).startsWith("CONNECTED");
        }
    }

    @Test
    void plainGet_answersWithTheCommonErrorBody(@LocalServerPort int port) throws Exception {
        String cevap = httpGet(port, "");

        assertThat(cevap).startsWith("HTTP/1.1 400").contains("application/json")
                .contains("\"status\":400", "\"error\":\"Bad Request\"", "\"path\":\"/ws\"",
                        "\"message\":\"WebSocket el sıkışması geçersiz\"", "\"timestamp\"");
    }

    @Test
    void wrongWebSocketVersion_answersWithTheCommonErrorBody(@LocalServerPort int port) throws Exception {
        String cevap = httpGet(port, "Upgrade: websocket\r\nConnection: Upgrade\r\n"
                + "Sec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==\r\nSec-WebSocket-Version: 8\r\n");

        assertThat(cevap).startsWith("HTTP/1.1 426").contains("Sec-WebSocket-Version: 13")
                .contains("\"status\":426", "\"message\":\"Desteklenmeyen WebSocket sürümü; 13 kullanın\"");
    }

    // Tomcat kapatma karesine cevap bekleseydi bağlantı, sayımdan çıktıktan sonra da bellekte dururdu.
    @ParameterizedTest
    @ValueSource(strings = {"CONNECT\naccept-version:1.2\n\n\0", "BILINMEYEN\n\n\0"})
    void refusedClientThatDoesNotAnswerTheClose_isDisconnectedAtOnce(String kare, @LocalServerPort int port)
            throws Exception {
        try (Socket soket = new Socket("localhost", port)) {
            soket.setSoTimeout(3_000);
            OutputStream cikis = soket.getOutputStream();
            cikis.write(("GET /ws HTTP/1.1\r\nHost: localhost\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n"
                    + "Sec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==\r\nSec-WebSocket-Version: 13\r\n\r\n")
                    .getBytes(StandardCharsets.US_ASCII));
            kareYaz(cikis, kare);

            // Akışın sonu: sunucu TCP bağlantısını kapattı.
            assertThat(new String(soket.getInputStream().readAllBytes(), StandardCharsets.UTF_8))
                    .contains("ERROR");
        }
    }

    // --- El sıkışma ---

    @Test
    void handshake_fromForeignOrigin_isRefused() {
        WebSocketHttpHeaders basliklar = new WebSocketHttpHeaders();
        basliklar.setOrigin("http://kotu.example");

        Connection baglanti = istemci.open(uye.bearer(), basliklar, istemci.url());

        assertThatThrownBy(baglanti::awaitConnected).isInstanceOf(AssertionError.class)
                .hasStackTraceContaining("403");
    }

    @Test
    void handshake_fromAllowedOrigin_isAccepted() {
        WebSocketHttpHeaders basliklar = new WebSocketHttpHeaders();
        basliklar.setOrigin("http://localhost:5173");

        istemci.open(uye.bearer(), basliklar, istemci.url()).awaitConnected();
    }

    @Test
    void identity_comesOnlyFromTheConnectFrame() {
        WebSocketHttpHeaders basliklar = new WebSocketHttpHeaders();
        basliklar.add("Authorization", uye.bearer());
        String adres = istemci.url() + "?access_token=" + uye.bearer().substring("Bearer ".length());

        Connection baglanti = istemci.open(null, basliklar, adres);

        assertThat(baglanti.awaitError()).isEqualTo("Kimlik doğrulaması gerekli");
    }

    @Test
    void handshake_ignoresABrokenAuthorizationHeader() {
        WebSocketHttpHeaders basliklar = new WebSocketHttpHeaders();
        basliklar.add("Authorization", "Bearer bozuk");

        istemci.open(uye.bearer(), basliklar, istemci.url()).awaitConnected();
    }

    // --- Abonelik ve gönderme ---

    @Test
    void subscription_ofNonMember_isRefused_likeOverRest() {
        TestUser yabanci = users.create();
        Connection baglanti = istemci.connect(yabanci.bearer());

        baglanti.subscribe("/topic/rooms/" + oda + "/events");

        assertThat(baglanti.awaitError()).isEqualTo(UYE_DEGIL);
        baglanti.awaitClosed();
    }

    @Test
    void stateSubscription_ofNonMember_isRefused() {
        Connection baglanti = istemci.connect(users.create().bearer());

        BlockingQueue<String> durum = baglanti.subscribe("/app/rooms/" + oda + "/state");

        assertThat(baglanti.awaitError()).isEqualTo(UYE_DEGIL);
        assertThat(durum).isEmpty();
    }

    @Test
    void platformAdmin_hasNoPrivilege() {
        Connection baglanti = istemci.connect(users.admin().bearer());

        baglanti.subscribe("/topic/rooms/" + oda + "/events");

        assertThat(baglanti.awaitError()).isEqualTo(UYE_DEGIL);
    }

    @Test
    void subscription_toMissingRoom_isRefused() {
        Connection baglanti = istemci.connect(uye.bearer());

        baglanti.subscribe("/topic/rooms/999999999/events");

        assertThat(baglanti.awaitError()).isEqualTo("Oda bulunamadı: id=999999999");
    }

    @Test
    void subscription_toAnotherRoomAfterAnAcceptedOne_isRefused() {
        Long baskaOda = oda(RoomType.STUDY, RoomVisibility.PRIVATE);
        Connection baglanti = istemci.connect(uye.bearer());
        BlockingQueue<String> olaylar = baglanti.join(oda);

        baglanti.subscribe("/topic/rooms/" + baskaOda + "/events");

        assertThat(baglanti.awaitError()).isEqualTo(UYE_DEGIL);
        baglanti.awaitClosed();
        mesajYaz(sahip, baskaOda, "başka oda");
        assertThat(olaylar).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"/topic/**", "/topic/rooms/*/events", "/topic/rooms/{id}/*", "/topic/rooms/{id}/events/",
            "/topic/rooms/0{id}/events", "/topic/rooms/99999999999999999999/events", "/topic", "/queue/errors",
            "/queue/errors-userabc", "/user/1/queue/errors", "/user/queue/*", "/app/rooms/{id}/other",
            "/app/rooms/{id}/events", "/topic/rooms/{id}/state", "/user/queue/errors/x"})
    void anyOtherDestination_isRefused(String hedef) {
        Connection baglanti = istemci.connect(uye.bearer());

        baglanti.subscribe(hedef.replace("{id}", String.valueOf(oda)));

        assertThat(baglanti.awaitError()).isEqualTo(REDDEDILDI);
        baglanti.awaitClosed();
    }

    @ParameterizedTest
    @ValueSource(strings = {"/topic/rooms/{id}/events", "/queue/errors", "/user/{user}/queue/errors",
            "/app/rooms/{id}/state", "/app/olmayan"})
    void send_isRefused_andReachesNobody(String hedef) {
        BlockingQueue<String> olaylar = istemci.connect(sahip.bearer()).join(oda);
        Connection gonderen = istemci.connect(uye.bearer());

        gonderen.awaitConnected().send(
                hedef.replace("{id}", String.valueOf(oda)).replace("{user}", String.valueOf(sahip.id())),
                "{\"type\":\"MESSAGE_CREATED\"}".getBytes(StandardCharsets.UTF_8));

        assertThat(gonderen.awaitError()).isEqualTo(REDDEDILDI);
        gonderen.awaitClosed();
        mesajYaz(sahip, oda, "gerçek");
        assertThat(poll(olaylar)).contains("gerçek");
        assertThat(olaylar).isEmpty();
    }

    @Test
    void userQueue_deliversOnlyToItsOwner() {
        Connection kendisi = istemci.connect(uye.bearer());
        BlockingQueue<String> kendiKuyrugu = kendisi.subscribe("/user/queue/errors");
        kendisi.awaitState(oda);
        Connection baskasi = istemci.connect(sahip.bearer());
        BlockingQueue<String> baskaKuyruk = baskasi.subscribe("/user/queue/errors");
        baskasi.awaitState(oda);
        SimpMessagingTemplate mesajci = baglam.getBean(SimpMessagingTemplate.class);

        mesajci.convertAndSendToUser(String.valueOf(uye.id()), "/queue/errors", "yalniz-uye");
        mesajci.convertAndSendToUser(String.valueOf(sahip.id()), "/queue/errors", "yalniz-sahip");

        assertThat(poll(kendiKuyrugu)).isEqualTo("yalniz-uye");
        assertThat(poll(baskaKuyruk)).isEqualTo("yalniz-sahip");
        assertThat(kendiKuyrugu).isEmpty();
    }

    // --- Durum ---

    @Test
    void state_withoutRunningSession_hasOnlyEmptyFields() {
        String durum = istemci.connect(uye.bearer()).awaitState(oda);

        assertThat(durum).isEqualTo("{\"playback\":null,\"phase\":null,\"onlineUserIds\":null}");
    }

    @Test
    void state_givesThePhaseOfTheRunningSession() {
        String oturum = "/api/study-sessions";
        var yeni = send(POST, sahip, oturum,
                "{\"roomId\":" + oda + ",\"title\":\"Tur\",\"focusMinutes\":25,\"breakMinutes\":5,\"rounds\":2}");
        assertThat(yeni).hasStatus(201);
        Integer id = read(yeni, "$.id");
        assertThat(send(PATCH, sahip, oturum + "/" + id, "{\"status\":\"RUNNING\"}")).hasStatusOk();

        String durum = istemci.connect(uye.bearer()).awaitState(oda);

        assertThat((String) JsonPath.read(durum, "$.phase.kind")).isEqualTo("FOCUS");
        assertThat((Integer) JsonPath.read(durum, "$.phase.round")).isEqualTo(1);
    }

    // --- Yayın ---

    @Test
    void messageOverRest_reachesEverySubscriber() {
        BlockingQueue<String> birinci = istemci.connect(sahip.bearer()).join(oda);
        BlockingQueue<String> ikinci = istemci.connect(uye.bearer()).join(oda);

        mesajYaz(uye, oda, "merhaba");

        for (BlockingQueue<String> olaylar : List.of(birinci, ikinci)) {
            String olay = poll(olaylar);
            assertThat((String) JsonPath.read(olay, "$.type")).isEqualTo("MESSAGE_CREATED");
            assertThat((Integer) JsonPath.read(olay, "$.roomId")).isEqualTo(oda.intValue());
            assertThat((String) JsonPath.read(olay, "$.payload.content")).isEqualTo("merhaba");
            assertThat((Integer) JsonPath.read(olay, "$.payload.authorId")).isEqualTo(uye.id().intValue());
            assertThat(Instant.parse(JsonPath.read(olay, "$.at"))).isBeforeOrEqualTo(Instant.now());
            assertThat(Instant.parse(JsonPath.read(olay, "$.payload.sentAt"))).isBeforeOrEqualTo(Instant.now());
        }
    }

    @Test
    void rolledBackTransaction_sendsNothing_andEventWithoutTransactionIsSent() {
        BlockingQueue<String> olaylar = istemci.connect(uye.bearer()).join(oda);

        islem.executeWithoutResult(durum -> {
            yayinci.publishEvent(olay(RoomEventType.QUEUE_CHANGED, "geri alınan"));
            durum.setRollbackOnly();
        });
        yayinci.publishEvent(olay(RoomEventType.PHASE_CHANGED, "işlemsiz"));

        assertThat((String) JsonPath.read(poll(olaylar), "$.payload")).isEqualTo("işlemsiz");
        assertThat(olaylar).isEmpty();
    }

    @Test
    void events_arriveInTheOrderTheyWereSent() {
        BlockingQueue<String> olaylar = istemci.connect(uye.bearer()).join(oda);

        for (int i = 0; i < 200; i++) {
            yayinci.publishEvent(olay(RoomEventType.QUEUE_CHANGED, i));
        }

        for (int i = 0; i < 200; i++) {
            assertThat((Integer) JsonPath.read(poll(olaylar), "$.payload")).isEqualTo(i);
        }
    }

    // --- Erişimin bitmesi ---

    @Test
    void kickedMember_stopsReceiving() {
        BlockingQueue<String> sahibinkiler = istemci.connect(sahip.bearer()).join(oda);
        Connection birinci = istemci.connect(uye.bearer());
        BlockingQueue<String> birincininkiler = birinci.join(oda);
        Connection ikinci = istemci.connect(uye.bearer());
        BlockingQueue<String> ikincininkiler = ikinci.join(oda);

        assertThat(send(DELETE, sahip, "/api/rooms/" + oda + "/members/" + uye.id(), null)).hasStatus(204);
        mesajYaz(sahip, oda, "çıkarıldıktan sonra");

        birinci.awaitClosed();
        ikinci.awaitClosed();
        String cikarilma = poll(sahibinkiler);
        assertThat((String) JsonPath.read(cikarilma, "$.type")).isEqualTo("MEMBER_REMOVED");
        // Neden (çıkarıldı, ayrıldı, hesabı silindi) REST'te de üyelere söylenmez.
        assertThat((Map<String, Object>) JsonPath.read(cikarilma, "$.payload"))
                .containsOnly(Map.entry("userId", uye.id().intValue()));
        assertThat(poll(sahibinkiler)).contains("çıkarıldıktan sonra");
        assertThat(birincininkiler).isEmpty();
        assertThat(ikincininkiler).isEmpty();

        Connection yeniden = istemci.connect(uye.bearer());
        yeniden.subscribe("/topic/rooms/" + oda + "/events");
        assertThat(yeniden.awaitError()).isEqualTo(UYE_DEGIL);
    }

    @Test
    void memberWhoLeaves_isDisconnected_alsoFromOtherRooms() {
        Long digerOda = oda(RoomType.STUDY, RoomVisibility.PRIVATE);
        rooms.addMember(digerOda, uye, RoomRole.MEMBER);
        Connection baglanti = istemci.connect(uye.bearer());
        baglanti.join(digerOda);
        Connection sahibinki = istemci.connect(sahip.bearer());
        sahibinki.join(oda);

        assertThat(send(DELETE, uye, "/api/rooms/" + oda + "/members/" + uye.id(), null)).hasStatus(204);

        baglanti.awaitClosed();
        assertThat(sahibinki.isOpen()).isTrue();
        istemci.connect(uye.bearer()).join(digerOda);
    }

    @Test
    void eventSentWhileTheRemovalCommits_doesNotReachTheRemovedMember() {
        Connection sahibinki = istemci.connect(sahip.bearer());
        BlockingQueue<String> sahibinOlaylari = sahibinki.join(oda);
        Connection cikarilan = istemci.connect(uye.bearer());
        BlockingQueue<String> olaylar = cikarilan.join(oda);

        islem.executeWithoutResult(durum -> {
            // Commit'ten hemen sonra, bağlantılar daha kapatılmadan başka bir iş parçacığının yayını.
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public int getOrder() {
                    return HIGHEST_PRECEDENCE;
                }

                @Override
                public void afterCommit() {
                    CompletableFuture.runAsync(() -> yayinci.publishEvent(olay(RoomEventType.QUEUE_CHANGED, 1)))
                            .orTimeout(5, TimeUnit.SECONDS)
                            .join();
                }
            });
            yayinci.publishEvent(cikarma(uye));
        });

        cikarilan.awaitClosed();
        assertThat(poll(sahibinOlaylari)).contains("QUEUE_CHANGED");
        assertThat(poll(sahibinOlaylari)).contains("MEMBER_REMOVED");
        assertThat(olaylar).isEmpty();
    }

    @Test
    void rolledBackRemoval_keepsTheConnection() {
        Connection baglanti = istemci.connect(uye.bearer());
        BlockingQueue<String> olaylar = baglanti.join(oda);

        islem.executeWithoutResult(durum -> {
            yayinci.publishEvent(cikarma(uye));
            durum.setRollbackOnly();
        });
        mesajYaz(sahip, oda, "hâlâ üye");

        assertThat(poll(olaylar)).contains("hâlâ üye");
        assertThat(baglanti.isOpen()).isTrue();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void removalRolledBackAfterTheHold_closesTheSocket_soThatNothingIsMissedSilently(boolean hesapOlayi) {
        Connection baglanti = istemci.connect(uye.bearer());
        baglanti.join(oda);

        assertThatThrownBy(() -> islem.executeWithoutResult(durum -> {
            yayinci.publishEvent(hesapOlayi ? new AccountAccessEnded(uye.id()) : cikarma(uye));
            // Olaydan sonra kaydedilir: bekletme alınır, commit ondan sonra başarısız olur.
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void beforeCommit(boolean saltOkunur) {
                    throw new IllegalStateException("commit olmadı");
                }
            });
        })).isInstanceOf(IllegalStateException.class);

        baglanti.awaitClosed();
        istemci.connect(uye.bearer()).join(oda);
    }

    @Test
    void roomDeletion_tellsTheSubscribers_thenDisconnectsThem() {
        Connection birinci = istemci.connect(sahip.bearer());
        BlockingQueue<String> birincininkiler = birinci.join(oda);
        Connection ikinci = istemci.connect(uye.bearer());
        BlockingQueue<String> ikincininkiler = ikinci.join(oda);

        // Silmeden hemen önceki olaylar hâlâ yazılırken de son olay kaybolmaz.
        for (int i = 0; i < 100; i++) {
            yayinci.publishEvent(olay(RoomEventType.QUEUE_CHANGED, i));
        }
        assertThat(send(DELETE, sahip, "/api/rooms/" + oda, null)).hasStatus(204);

        for (int i = 0; i < 100; i++) {
            assertThat(poll(birincininkiler)).contains("QUEUE_CHANGED");
            assertThat(poll(ikincininkiler)).contains("QUEUE_CHANGED");
        }
        assertThat((String) JsonPath.read(poll(birincininkiler), "$.type")).isEqualTo("ROOM_DELETED");
        assertThat((String) JsonPath.read(poll(ikincininkiler), "$.type")).isEqualTo("ROOM_DELETED");
        birinci.awaitClosed();
        ikinci.awaitClosed();
    }

    @Test
    void disablingAnAccount_disconnectsIt_byPatchAndByPut() {
        TestUser yonetici = users.admin();
        for (var yontem : List.of(PATCH, PUT)) {
            TestUser kisi = users.create();
            Connection baglanti = istemci.connect(kisi.bearer());
            baglanti.subscribe("/user/queue/errors");
            String ad = "rt-" + kisi.id();
            String govde = yontem == PATCH ? "{\"enabled\":false}"
                    : "{\"username\":\"" + ad + "\",\"password\":\"" + TestUsers.PASSWORD + "\",\"email\":\"" + ad
                            + "@example.com\",\"displayName\":\"" + ad + "\",\"enabled\":false,\"roles\":[\"ROLE_USER\"]}";

            assertThat(send(yontem, yonetici, "/api/users/" + kisi.id(), govde)).hasStatusOk();

            baglanti.awaitClosed();
        }
    }

    @Test
    void updatingAnAccountWithoutDisablingIt_keepsTheConnection() {
        TestUser yonetici = users.admin();
        Connection baglanti = istemci.connect(uye.bearer());
        BlockingQueue<String> olaylar = baglanti.join(oda);

        assertThat(send(PATCH, yonetici, "/api/users/" + uye.id(), "{\"displayName\":\"Yeni\",\"enabled\":true}"))
                .hasStatusOk();
        mesajYaz(sahip, oda, "sürüyor");

        assertThat(poll(olaylar)).contains("sürüyor");
        assertThat(baglanti.isOpen()).isTrue();
    }

    @Test
    void deletingAnAccountWithoutRooms_disconnectsIt() {
        TestUser kisi = users.create();
        Connection baglanti = istemci.connect(kisi.bearer());
        baglanti.subscribe("/user/queue/errors");

        hesabiSil(kisi);

        baglanti.awaitClosed();
    }

    // --- Yavaş istemci, günlük, zamanlayıcı ---

    @Test
    void manyClientsThatStopReading_holdUpNobody(@LocalServerPort int port) throws Exception {
        BlockingQueue<String> saglikli = istemci.connect(sahip.bearer()).join(oda);
        TestUser ikinci = users.create();
        TestUser ucuncu = users.create();
        rooms.addMember(oda, ikinci, RoomRole.MEMBER);
        rooms.addMember(oda, ucuncu, RoomRole.MEMBER);
        List<Socket> olular = new ArrayList<>();
        try {
            for (int i = 0; i < 21; i++) {
                olular.add(okumayanIstemci(port, List.of(uye, ikinci, ucuncu).get(i % 3)));
            }
            String buyuk = "x".repeat(200_000);

            Instant baslangic = Instant.now();
            // Sağlıklı istemci her olayı bekleyerek alır; okumayanların TCP tamponu dolar ve gönderimleri takılır.
            for (int i = 0; i < 40; i++) {
                yayinci.publishEvent(olay(RoomEventType.QUEUE_CHANGED, buyuk));
                String gelen = poll(saglikli);
                // Kurulumda yayınlanan küçük olaylardan geç gelenler atlanır.
                while (gelen != null && !gelen.contains(buyuk)) {
                    gelen = poll(saglikli);
                }
                assertThat(gelen).isNotNull();
            }
            assertThat(send(DELETE, sahip, "/api/rooms/" + oda + "/members/" + uye.id(), null)).hasStatus(204);

            assertThat(Duration.between(baslangic, Instant.now())).isLessThan(Duration.ofSeconds(8));
        } finally {
            for (Socket olu : olular) {
                olu.close();
            }
        }
    }

    @Test
    void messageContent_isNotLoggedByTheMessagingFramework_evenWithDebugRoot() {
        Logger kok = (Logger) LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
        Level eski = kok.getLevel();
        ListAppender<ILoggingEvent> kayitlar = new ListAppender<>();
        kayitlar.start();
        kok.addAppender(kayitlar);
        kok.setLevel(Level.DEBUG);
        String gizli = "gizli-icerik-93417";
        try {
            BlockingQueue<String> olaylar = istemci.connect(uye.bearer()).join(oda);
            mesajYaz(sahip, oda, gizli);
            assertThat(poll(olaylar)).contains(gizli);
        } finally {
            kok.setLevel(eski);
            kok.detachAppender(kayitlar);
        }

        // Sunucunun mesajlaşma sınıfları; test istemcisinin kendi günlüğü sayılmaz.
        assertThat(List.copyOf(kayitlar.list))
                .filteredOn(kayit -> !kayit.getLoggerName().contains("StompClient")
                        && (kayit.getLoggerName().startsWith("org.springframework.messaging")
                                || kayit.getLoggerName().startsWith("org.springframework.web.socket")
                                || kayit.getLoggerName().equals("org.springframework.web.SimpLogging")))
                .extracting(ILoggingEvent::getFormattedMessage)
                .noneMatch(satir -> satir.contains(gizli) || satir.contains(uye.bearer()));
    }

    @Test
    void scheduledTasks_keepTheirOwnPoolOfTwo() throws Exception {
        ScheduledProbe iz = baglam.getBean(ScheduledProbe.class);
        assertThat(iz.threadName.get(10, TimeUnit.SECONDS)).startsWith("scheduling-");
        ThreadPoolTaskScheduler zamanlayici = baglam.getBean("taskScheduler", ThreadPoolTaskScheduler.class);
        assertThat(zamanlayici.getScheduledThreadPoolExecutor().getCorePoolSize()).isEqualTo(2);
        assertThat(baglam.getBean("messageBrokerTaskScheduler")).isNotSameAs(zamanlayici);
        // Yavaş bir istemci de bu havuzu tutamaz: giden karelerin kendi yürütücüsü var.
        assertThat(baglam.getBean("clientOutboundChannel", ExecutorSubscribableChannel.class).getExecutor())
                .isSameAs(baglam.getBean("stompOutboundExecutor"));
    }

    // --- Yardımcılar ---

    private Long oda(RoomType tur, RoomVisibility gorunurluk) {
        return rooms.create(sahip, tur, gorunurluk, 10);
    }

    private void mesajYaz(TestUser yazar, Long roomId, String icerik) {
        assertThat(send(POST, yazar, "/api/rooms/" + roomId + "/messages", "{\"content\":\"" + icerik + "\"}"))
                .hasStatus(201);
    }

    private void hesabiSil(TestUser kisi) {
        assertThat(send(DELETE, kisi, "/api/me", "{\"password\":\"" + TestUsers.PASSWORD + "\"}")).hasStatus(204);
    }

    private RoomEvent olay(RoomEventType tur, Object govde) {
        return new RoomEvent(tur, oda, Instant.now(), govde);
    }

    private RoomEvent cikarma(TestUser kisi) {
        return olay(RoomEventType.MEMBER_REMOVED, new MemberRemoved(kisi.id(), MemberRemoved.Reason.REMOVED));
    }

    private String token(Long userId, Instant bitis) {
        JwtClaimsSet icerik = JwtClaimsSet.builder()
                .issuer("roommates")
                .subject(String.valueOf(userId))
                .issuedAt(bitis.minusSeconds(60))
                .expiresAt(bitis)
                .build();
        return "Bearer " + baglam.getBean(JwtEncoder.class)
                .encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), icerik))
                .getTokenValue();
    }

    /** El sıkışıp odaya abone olan, sonra soketten hiç okumayan üye. */
    private Socket okumayanIstemci(int port, TestUser kisi) throws Exception {
        Socket soket = new Socket();
        soket.setReceiveBufferSize(1024);
        soket.connect(new java.net.InetSocketAddress("localhost", port));
        OutputStream cikis = soket.getOutputStream();
        cikis.write(("GET /ws HTTP/1.1\r\nHost: localhost\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n"
                + "Sec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==\r\nSec-WebSocket-Version: 13\r\n\r\n")
                .getBytes(StandardCharsets.US_ASCII));
        kareYaz(cikis, "CONNECT\naccept-version:1.2\nAuthorization:" + kisi.bearer() + "\n\n\0");
        kareYaz(cikis, "SUBSCRIBE\nid:0\ndestination:/topic/rooms/" + oda + "/events\n\n\0");
        // Aboneliğin kaydı ancak yayınla görülür: ilk olayın baytları gelene kadar yayınla.
        StringBuilder gelen = new StringBuilder();
        soket.setSoTimeout(200);
        byte[] tampon = new byte[512];
        for (int deneme = 0; deneme < 50 && gelen.indexOf("MESSAGE") < 0; deneme++) {
            yayinci.publishEvent(olay(RoomEventType.QUEUE_CHANGED, 0));
            try {
                int okunan = soket.getInputStream().read(tampon);
                gelen.append(new String(tampon, 0, Math.max(okunan, 0), StandardCharsets.UTF_8));
            } catch (java.net.SocketTimeoutException henuz) {
                // Yeniden dene.
            }
        }
        assertThat(gelen).contains("MESSAGE");
        return soket;
    }

    static String handshake(int port) {
        try {
            return httpGet(port, "Upgrade: websocket\r\nConnection: Upgrade\r\n"
                    + "Sec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==\r\nSec-WebSocket-Version: 13\r\n");
        } catch (Exception hata) {
            throw new AssertionError(hata);
        }
    }

    private static String httpGet(int port, String basliklar) throws Exception {
        try (Socket soket = new Socket("localhost", port)) {
            soket.setSoTimeout(5_000);
            soket.getOutputStream().write(("GET /ws HTTP/1.1\r\nHost: localhost\r\n" + basliklar + "\r\n")
                    .getBytes(StandardCharsets.US_ASCII));
            StringBuilder cevap = new StringBuilder();
            byte[] tampon = new byte[1024];
            while (cevap.indexOf("}") < 0) {
                int okunan = soket.getInputStream().read(tampon);
                if (okunan < 0) {
                    break;
                }
                cevap.append(new String(tampon, 0, okunan, StandardCharsets.UTF_8));
            }
            return cevap.toString();
        }
    }

    /** İstemciden sunucuya maskeli metin karesi (maske sıfır). */
    private static void kareYaz(OutputStream cikis, String metin) throws Exception {
        byte[] veri = metin.getBytes(StandardCharsets.UTF_8);
        cikis.write(0x81);
        cikis.write(0x80 | 126);
        cikis.write(veri.length >> 8);
        cikis.write(veri.length & 0xff);
        cikis.write(new byte[4]);
        cikis.write(veri);
        cikis.flush();
    }

    static class ScheduledProbe {
        final CompletableFuture<String> threadName = new CompletableFuture<>();

        @Scheduled(initialDelay = 0, fixedDelay = 3_600_000)
        public void record() {
            threadName.complete(Thread.currentThread().getName());
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class ScheduledProbeConfig {
        @Bean
        ScheduledProbe scheduledProbe() {
            return new ScheduledProbe();
        }
    }
}
