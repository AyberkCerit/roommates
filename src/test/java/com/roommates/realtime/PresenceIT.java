package com.roommates.realtime;

import static com.roommates.realtime.RealtimeClient.poll;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.HttpMethod.DELETE;
import static org.springframework.http.HttpMethod.GET;
import static org.springframework.http.HttpMethod.PATCH;
import static org.springframework.http.HttpMethod.POST;

import java.io.OutputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.BlockingQueue;

import jakarta.persistence.EntityManagerFactory;

import com.jayway.jsonpath.JsonPath;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;

import com.roommates.common.event.RoomEvent;
import com.roommates.common.event.RoomEventType;
import com.roommates.realtime.RealtimeClient.Connection;
import com.roommates.room.RoomRole;
import com.roommates.room.RoomType;
import com.roommates.room.RoomVisibility;
import com.roommates.support.AbstractIT;
import com.roommates.support.QueryCount;
import com.roommates.support.TestUsers.TestUser;

/** Çevrimiçi üyeler (ZMN-07); kalp atışı testte 200 ms'dir, yani 600 ms sessiz kalan istemci bırakılır. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "roommates.realtime.heartbeat=200ms")
class PresenceIT extends AbstractIT {
    private ApplicationContext baglam;
    private ApplicationEventPublisher yayinci;
    private WebSocketSessions defter;
    private RealtimeClient istemci;
    private int port;

    private TestUser sahip;
    private TestUser uye;
    private Long oda;

    @BeforeEach
    void hazirla(ApplicationContext baglam, @LocalServerPort int port) {
        this.baglam = baglam;
        this.port = port;
        yayinci = baglam;
        defter = baglam.getBean(WebSocketSessions.class);
        istemci = new RealtimeClient(port);
        sahip = users.create();
        uye = users.create();
        oda = oda();
    }

    @AfterEach
    void kapat() {
        istemci.close();
        // Sonraki test boş defterle başlasın; bırakılmayan bağlantı burada yakalanır.
        awaitConnections(0);
    }

    @Test
    void subscribing_makesTheMemberOnline_andTellsTheRoom() {
        TestUser uzakta = users.create();
        rooms.addMember(oda, uzakta, RoomRole.MEMBER);
        assertOnline(sahip, false);
        BlockingQueue<String> olaylar = gozlemci();

        istemci.connect(uye.bearer()).subscribe("/topic/rooms/" + oda + "/events");

        assertPresence(poll(olaylar), uye, true);
        assertOnline(sahip, true);
        assertOnline(uye, true);
        assertOnline(uzakta, false);
    }

    @Test
    void state_listsTheOnlineMembersInOrder_includingTheSubscriber() {
        gozlemci();
        Connection baglanti = istemci.connect(uye.bearer());
        baglanti.subscribe("/topic/rooms/" + oda + "/events");

        String durum = baglanti.awaitState(oda);

        assertThat(JsonPath.<List<Integer>>read(durum, "$.onlineUserIds"))
                .containsExactly(sahip.id().intValue(), uye.id().intValue());
    }

    @Test
    void stateSubscriptionAlone_doesNotMakeOnline() {
        BlockingQueue<String> olaylar = gozlemci();

        String durum = istemci.connect(uye.bearer()).awaitState(oda);

        assertThat(JsonPath.<List<Integer>>read(durum, "$.onlineUserIds"))
                .containsExactly(sahip.id().intValue());
        assertOnline(uye, false);
        assertNothingElse(olaylar);
    }

    @Test
    void twoTabs_countTogether_andTheLastOneEndsIt() {
        BlockingQueue<String> olaylar = gozlemci();
        Connection birinci = istemci.connect(uye.bearer());
        birinci.join(oda);
        Connection ikinci = istemci.connect(uye.bearer());
        ikinci.join(oda);
        assertPresence(poll(olaylar), uye, true);

        birinci.disconnect();
        awaitConnections(2);

        assertOnline(uye, true);
        assertNothingElse(olaylar);
        ikinci.disconnect();
        assertPresence(poll(olaylar), uye, false);
        assertOnline(uye, false);
        assertNothingElse(olaylar);
    }

    @Test
    void unsubscribing_endsIt_withoutClosingTheConnection() {
        BlockingQueue<String> olaylar = gozlemci();
        try (RawSocket soket = baglan(uye)) {
            abone(soket, "a", oda);
            abone(soket, "b", oda);
            assertPresence(poll(olaylar), uye, true);

            soket.send("UNSUBSCRIBE", "id:a");
            isle(soket, oda);
            assertOnline(uye, true);
            assertNothingElse(olaylar);

            soket.send("UNSUBSCRIBE", "id:b");
            assertPresence(poll(olaylar), uye, false);
            assertOnline(uye, false);
            assertThat(soket.closed).isNotDone();

            abone(soket, "a", oda);
            assertPresence(poll(olaylar), uye, true);
        }
        assertPresence(poll(olaylar), uye, false);
    }

    // Aracı aynı id'li ikinci aboneliği yok sayar: olay almayan bağlantı çevrimiçi sayılmaz.
    @Test
    void subscriptionIgnoredByTheBroker_doesNotCount() {
        BlockingQueue<String> olaylar = gozlemci();
        try (RawSocket soket = baglan(uye)) {
            soket.send("SUBSCRIBE", "id:a", "destination:/user/queue/errors");

            soket.send("SUBSCRIBE", "id:a", "destination:/topic/rooms/" + oda + "/events");
            isle(soket, oda);

            assertOnline(uye, false);
            assertNothingElse(olaylar);
        }
    }

    @Test
    void eachRoomHasItsOwnPresence() {
        Long digerOda = oda();
        BlockingQueue<String> olaylar = gozlemci();

        Connection baglanti = istemci.connect(uye.bearer());
        baglanti.join(digerOda);

        assertOnline(uye, false);
        assertThat(defter.onlineUserIds(digerOda)).containsExactly(uye.id());
        assertNothingElse(olaylar);
    }

    @Test
    void refusedSubscription_doesNotCount() {
        TestUser yabanci = users.create();
        BlockingQueue<String> olaylar = gozlemci();

        Connection baglanti = istemci.connect(yabanci.bearer());
        baglanti.subscribe("/topic/rooms/" + oda + "/events");
        baglanti.awaitError();
        baglanti.awaitClosed();

        assertThat(defter.onlineUserIds(oda)).containsExactly(sahip.id());
        assertNothingElse(olaylar);
    }

    @Test
    void droppedTcpConnection_endsIt() throws Exception {
        BlockingQueue<String> olaylar = gozlemci();
        try (Socket soket = hamBaglanti(uye)) {
            assertPresence(poll(olaylar), uye, true);
        }

        assertPresence(poll(olaylar), uye, false);
        assertOnline(uye, false);
    }

    // Soket açık ama istemci sustu: söz verdiği kalp atışları gelmeyince aracı üç aralık sonunda bırakır.
    @Test
    void silentClient_isDroppedAfterThreeMissedHeartbeats() {
        BlockingQueue<String> olaylar = gozlemci();
        try (RawSocket soket = new RawSocket(istemci.url())) {
            soket.send("CONNECT", "accept-version:1.2", "heart-beat:200,0", "Authorization:" + uye.bearer());
            assertThat(soket.awaitFrame()).startsWith("CONNECTED").contains("heart-beat:200,200");
            Instant baslangic = Instant.now();
            soket.send("SUBSCRIBE", "id:a", "destination:/topic/rooms/" + oda + "/events");
            assertPresence(poll(olaylar), uye, true);

            assertPresence(poll(olaylar), uye, false);

            assertThat(Duration.between(baslangic, Instant.now()))
                    .isBetween(Duration.ofMillis(500), Duration.ofSeconds(5));
            soket.awaitClosed();
        }
    }

    // Aracı DISCONNECT'te oturumu unutur ve soketi açık bırakır; makbuzu alan istemci de kapatmayabilir.
    @Test
    void disconnectFrame_endsPresence_andTheServerClosesTheSocket() {
        BlockingQueue<String> olaylar = gozlemci();
        try (RawSocket soket = baglan(uye)) {
            abone(soket, "a", oda);
            assertPresence(poll(olaylar), uye, true);
            Instant baslangic = Instant.now();

            // Aynı mesajdaki ve sonraki kareler etkisizdir.
            soket.send("DISCONNECT", "receipt:son", "", "\0SUBSCRIBE", "id:b",
                    "destination:/topic/rooms/" + oda + "/events");
            soket.send("SUBSCRIBE", "id:c", "destination:/topic/rooms/" + oda + "/events");

            assertThat(soket.awaitFrame()).startsWith("RECEIPT").contains("receipt-id:son");
            assertPresence(poll(olaylar), uye, false);
            assertOnline(uye, false);
            soket.awaitClosed();
            assertThat(Duration.between(baslangic, Instant.now())).isLessThan(Duration.ofSeconds(6));
            assertThat(soket.frames).isEmpty();
            assertNothingElse(olaylar);
        }
    }

    @Test
    void disconnectFrameWithoutReceipt_alsoEndsInAClosedSocket() {
        BlockingQueue<String> olaylar = gozlemci();
        try (RawSocket soket = baglan(uye)) {
            abone(soket, "a", oda);
            assertPresence(poll(olaylar), uye, true);

            soket.send("DISCONNECT");

            assertPresence(poll(olaylar), uye, false);
            soket.awaitClosed();
            assertNothingElse(olaylar);
        }
    }

    @Test
    void removingAMember_endsTheirPresence_once() {
        BlockingQueue<String> olaylar = gozlemci();
        istemci.connect(uye.bearer()).join(oda);
        istemci.connect(uye.bearer()).join(oda);
        assertPresence(poll(olaylar), uye, true);

        assertThat(send(DELETE, sahip, "/api/rooms/" + oda + "/members/" + uye.id(), null)).hasStatus(204);

        // İki olayın sırası önemsizdir.
        List<String> gelenler = List.of(poll(olaylar), poll(olaylar));
        assertThat(gelenler).extracting(olay -> JsonPath.<String>read(olay, "$.type"))
                .containsExactlyInAnyOrder("MEMBER_REMOVED", "PRESENCE_CHANGED");
        awaitConnections(1);
        assertThat(defter.onlineUserIds(oda)).containsExactly(sahip.id());
        assertNothingElse(olaylar);
    }

    @Test
    void disablingAnAccount_endsItsPresence() {
        BlockingQueue<String> olaylar = gozlemci();
        istemci.connect(uye.bearer()).join(oda);
        assertPresence(poll(olaylar), uye, true);

        assertThat(send(PATCH, users.admin(), "/api/users/" + uye.id(), "{\"enabled\":false}")).hasStatusOk();

        assertPresence(poll(olaylar), uye, false);
        assertOnline(uye, false);
    }

    @Test
    void deletedRoom_getsNoPresenceEvent() {
        BlockingQueue<String> sahibinkiler = gozlemci();
        Connection baglanti = istemci.connect(uye.bearer());
        BlockingQueue<String> uyeninkiler = baglanti.subscribe("/topic/rooms/" + oda + "/events");
        baglanti.awaitState(oda);
        assertPresence(poll(sahibinkiler), uye, true);
        assertPresence(poll(uyeninkiler), uye, true);

        assertThat(send(DELETE, sahip, "/api/rooms/" + oda, null)).hasStatus(204);

        assertThat(poll(sahibinkiler)).contains("ROOM_DELETED");
        assertThat(poll(uyeninkiler)).contains("ROOM_DELETED");
        awaitConnections(0);
        assertThat(defter.onlineUserIds(oda)).isEmpty();
        assertThat(sahibinkiler).isEmpty();
        assertThat(uyeninkiler).isEmpty();
    }

    @Test
    void presence_isNotActivity() {
        JdbcTemplate jdbc = baglam.getBean(JdbcTemplate.class);
        String sorgu = "SELECT last_activity_at FROM rooms WHERE id = ?";
        Timestamp once = jdbc.queryForObject(sorgu, Timestamp.class, oda);
        rooms.addMember(oda, users.create(), RoomRole.MEMBER);

        Connection baglanti = istemci.connect(uye.bearer());
        baglanti.join(oda);
        baglanti.disconnect();
        awaitConnections(0);

        assertThat(jdbc.queryForObject(sorgu, Timestamp.class, oda)).isEqualTo(once);
    }

    @Test
    void memberList_usesTheSameNumberOfQueries_forAnyNumberOfMembers() {
        istemci.connect(uye.bearer()).join(oda);
        String yol = "/api/rooms/" + oda + "/members?size=50";
        long ikiUye = sorguSayisi(yol, "$.content.length()", 2);
        for (int i = 0; i < 8; i++) {
            rooms.addMember(oda, users.create(), RoomRole.MEMBER);
        }

        assertThat(sorguSayisi(yol, "$.content.length()", 10)).isEqualTo(ikiUye);
    }

    @Test
    void banList_usesTheSameNumberOfQueries_forAnyNumberOfBans() {
        String yol = "/api/rooms/" + oda + "/bans?size=50";
        engelle(users.create());
        engelle(users.create());
        long ikiEngel = sorguSayisi(yol, "$.content.length()", 2);
        for (int i = 0; i < 6; i++) {
            engelle(users.create());
        }

        assertThat(sorguSayisi(yol, "$.content.length()", 8)).isEqualTo(ikiEngel);
    }

    // --- Yardımcılar ---

    private Long oda() {
        Long yeni = rooms.create(sahip, RoomType.STUDY, RoomVisibility.PRIVATE, 20);
        rooms.addMember(yeni, uye, RoomRole.MEMBER);
        return yeni;
    }

    /** Sahibin aboneliği: kendi "çevrimiçi" olayını almış, sırayı bekleyen kuyruk. */
    private BlockingQueue<String> gozlemci() {
        Connection baglanti = istemci.connect(sahip.bearer());
        BlockingQueue<String> olaylar = baglanti.subscribe("/topic/rooms/" + oda + "/events");
        assertPresence(poll(olaylar), sahip, true);
        baglanti.awaitState(oda);
        return olaylar;
    }

    private void assertPresence(String olay, TestUser kisi, boolean cevrimici) {
        assertThat(olay).isNotNull();
        assertThat((String) JsonPath.read(olay, "$.type")).as(olay).isEqualTo("PRESENCE_CHANGED");
        assertThat((Integer) JsonPath.read(olay, "$.payload.userId")).isEqualTo(kisi.id().intValue());
        assertThat((Boolean) JsonPath.read(olay, "$.payload.online")).isEqualTo(cevrimici);
    }

    /** Sırada başka olay yoktur: şimdi yayınlanan işaret ilk gelen olur. */
    private void assertNothingElse(BlockingQueue<String> olaylar) {
        yayinci.publishEvent(new RoomEvent(RoomEventType.QUEUE_CHANGED, oda, Instant.now(), "işaret"));
        assertThat(poll(olaylar)).contains("işaret");
    }

    private void assertOnline(TestUser kisi, boolean cevrimici) {
        var tek = send(GET, sahip, "/api/rooms/" + oda + "/members/" + kisi.id(), null);
        assertThat(tek).hasStatusOk();
        assertThat((Boolean) read(tek, "$.online")).isEqualTo(cevrimici);
        var liste = send(GET, sahip, "/api/rooms/" + oda + "/members?size=50", null);
        assertThat(liste).hasStatusOk();
        List<Boolean> satir = read(liste, "$.content[?(@.userId == " + kisi.id() + ")].online");
        assertThat(satir).containsExactly(cevrimici);
    }

    private long sorguSayisi(String yol, String uzunlukYolu, int beklenen) {
        return QueryCount.during(baglam.getBean(EntityManagerFactory.class), () -> {
            var cevap = send(GET, sahip, yol, null);
            assertThat(cevap).hasStatusOk();
            assertThat((Integer) read(cevap, uzunlukYolu)).isEqualTo(beklenen);
        });
    }

    private void engelle(TestUser kisi) {
        rooms.addMember(oda, kisi, RoomRole.MEMBER);
        assertThat(send(DELETE, sahip, "/api/rooms/" + oda + "/members/" + kisi.id(), null)).hasStatus(204);
    }

    private RawSocket baglan(TestUser kisi) {
        RawSocket soket = new RawSocket(istemci.url());
        soket.connect(kisi.bearer());
        assertThat(soket.awaitFrame()).startsWith("CONNECTED");
        return soket;
    }

    private void abone(RawSocket soket, String id, Long roomId) {
        soket.send("SUBSCRIBE", "id:" + id, "destination:/topic/rooms/" + roomId + "/events");
        isle(soket, roomId);
    }

    /** Durum cevabı gelince sunucu daha önce gönderilen kareleri işlemiştir. */
    private void isle(RawSocket soket, Long roomId) {
        String id = "durum-" + System.nanoTime();
        soket.send("SUBSCRIBE", "id:" + id, "destination:/app/rooms/" + roomId + "/state");
        String kare = soket.awaitFrame();
        while (!kare.contains("subscription:" + id)) {
            kare = soket.awaitFrame();
        }
        soket.send("UNSUBSCRIBE", "id:" + id);
    }

    private void awaitConnections(int sayi) {
        Instant son = Instant.now().plusSeconds(10);
        while (defter.connectionCount() != sayi && Instant.now().isBefore(son)) {
            Thread.onSpinWait();
        }
        assertThat(defter.connectionCount()).isEqualTo(sayi);
        // Bırakma sürüyorsa bitmesini bekler.
        defter.onlineUserIds(0L);
    }

    /** STOMP'u elle konuşan, kapanış karesi göndermeden koparılabilen soket. */
    private Socket hamBaglanti(TestUser kisi) throws Exception {
        Socket soket = new Socket("localhost", port);
        OutputStream cikis = soket.getOutputStream();
        cikis.write(("GET /ws HTTP/1.1\r\nHost: localhost\r\nUpgrade: websocket\r\nConnection: Upgrade\r\n"
                + "Sec-WebSocket-Key: dGhlIHNhbXBsZSBub25jZQ==\r\nSec-WebSocket-Version: 13\r\n\r\n")
                .getBytes(StandardCharsets.US_ASCII));
        kareYaz(cikis, "CONNECT\naccept-version:1.2\nAuthorization:" + kisi.bearer() + "\n\n\0");
        kareYaz(cikis, "SUBSCRIBE\nid:0\ndestination:/topic/rooms/" + oda + "/events\n\n\0");
        return soket;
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
}
