package com.roommates.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.HttpMethod.PATCH;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ApplicationContext;

import com.roommates.realtime.RealtimeClient.Connection;
import com.roommates.room.RoomType;
import com.roommates.room.RoomVisibility;
import com.roommates.support.AbstractIT;
import com.roommates.support.TestUsers.TestUser;

/** Bağlantı sınırları ve kapanan bağlantının bırakılması; sınırlar testte küçüktür. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "roommates.realtime.connect-timeout=2s",
        "roommates.realtime.closing-hold=0s",
        "roommates.realtime.max-connections=6",
        "roommates.realtime.max-pending-connections=3",
        "roommates.realtime.max-connections-per-user=2",
        "roommates.realtime.max-subscriptions=3"})
class RealtimeLimitsIT extends AbstractIT {
    private static final String KULLANICI_SINIRI = "Bu hesap için açık bağlantı sınırına ulaşıldı";
    private static final String ABONELIK_SINIRI = "Bağlantının abonelik sınırına ulaşıldı";

    private WebSocketSessions defter;
    private RealtimeClient istemci;
    private int port;
    private final List<RawSocket> soketler = new ArrayList<>();

    @BeforeEach
    void hazirla(ApplicationContext baglam, @LocalServerPort int port) {
        defter = baglam.getBean(WebSocketSessions.class);
        this.port = port;
        istemci = new RealtimeClient(port);
    }

    @AfterEach
    void kapat() {
        istemci.close();
        soketler.forEach(RawSocket::close);
        // Sonraki test sayaçları sıfırdan görsün; bu aynı zamanda bırakılmayan bağlantıyı yakalar.
        awaitReleased();
    }

    @Test
    void closedConnections_areReleased_alsoAfterAFailedAccountCheck() {
        TestUser kisi = users.create();
        Connection kapanan = istemci.connect(kisi.bearer());
        RawSocket kimliksiz = soket();
        // El sıkışma cevabı, sunucu bağlantıyı deftere almadan önce istemciye varabilir.
        awaitConnectionCount(2);
        assertThat(defter.timerCount()).isEqualTo(2);

        TestUser pasif = users.create();
        assertThat(send(PATCH, users.admin(), "/api/users/" + pasif.id(), "{\"enabled\":false}")).hasStatusOk();
        istemci.open(pasif.bearer()).awaitClosed();
        kapanan.disconnect();
        kimliksiz.close();

        awaitReleased();
    }

    @Test
    void connectionWithoutConnect_isClosedAtTheDeadline_andAcceptedOnesStay() throws Exception {
        Connection kabulEdilen = istemci.connect(users.create().bearer());
        Instant baslangic = Instant.now();
        RawSocket sessiz = soket();

        sessiz.awaitClosed();

        assertThat(Duration.between(baslangic, Instant.now())).isBetween(Duration.ofMillis(1900),
                Duration.ofSeconds(6));
        assertThat(kabulEdilen.isOpen()).isTrue();
    }

    @Test
    void pendingConnectionsBeyondTheLimit_areRefused_andExistingOnesStay() {
        List<RawSocket> bekleyenler = List.of(soket(), soket(), soket());

        refusedAtTheHandshake();

        bekleyenler.getFirst().connect(users.create().bearer());
        assertThat(bekleyenler.getFirst().awaitFrame()).startsWith("CONNECTED");
        // Kimliği doğrulanan artık bekleyen değildir: bir yeni yer açılır.
        soket().connect(users.create().bearer());
    }

    @Test
    void connectionsBeyondTheTotalLimit_areRefused_andExistingOnesStay() {
        List<Connection> acik = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            TestUser kisi = users.create();
            acik.add(istemci.connect(kisi.bearer()));
            acik.add(istemci.connect(kisi.bearer()));
        }

        refusedAtTheHandshake();

        assertThat(acik).allMatch(Connection::isOpen);
    }

    @Test
    void connectionsOfOneUserBeyondTheLimit_areRefused_andAClosedOneFreesItsPlace() {
        TestUser kisi = users.create();
        Connection birinci = istemci.connect(kisi.bearer());
        Connection ikinci = istemci.connect(kisi.bearer());

        Connection ucuncu = istemci.open(kisi.bearer());

        assertThat(ucuncu.awaitError()).isEqualTo(KULLANICI_SINIRI);
        ucuncu.awaitClosed();
        assertThat(birinci.isOpen()).isTrue();
        assertThat(ikinci.isOpen()).isTrue();
        birinci.disconnect();
        awaitConnectionCount(1);
        istemci.connect(kisi.bearer());
    }

    @Test
    void parallelConnects_neverExceedTheLimits_andCountsReturnToZero() throws Exception {
        TestUser kisi = users.create();
        try (var havuz = Executors.newFixedThreadPool(12)) {
            for (int tur = 0; tur < 3; tur++) {
                List<Future<String>> sonuclar = new ArrayList<>();
                for (int i = 0; i < 12; i++) {
                    sonuclar.add(havuz.submit(() -> {
                        RawSocket soket;
                        try {
                            soket = new RawSocket(istemci.url());
                        } catch (AssertionError elSikismadaCevrildi) {
                            return "";
                        }
                        // Test yarıda kalsa da kapatılsın diye ortak listeye.
                        synchronized (soketler) {
                            soketler.add(soket);
                        }
                        soket.connect(kisi.bearer());
                        return soket.awaitFrameOrClose();
                    }));
                }
                int kabul = 0;
                for (Future<String> sonuc : sonuclar) {
                    kabul += sonuc.get().startsWith("CONNECTED") ? 1 : 0;
                }
                // Bekleyen sınırı bazılarını baştan çevirebilir; kullanıcı sınırı ikiyi aşırmaz.
                assertThat(kabul).isBetween(1, 2);
                soketler.forEach(RawSocket::close);
                soketler.clear();
                awaitReleased();
            }
        }
    }

    @Test
    void subscriptionsBeyondTheLimit_areRefused_andUnsubscribingFreesOne() {
        TestUser sahip = users.create();
        Long oda = rooms.create(sahip, RoomType.STUDY, RoomVisibility.PRIVATE, 5);
        RawSocket soket = soket();
        soket.connect(sahip.bearer());
        assertThat(soket.awaitFrame()).startsWith("CONNECTED");
        String olaylar = "destination:/topic/rooms/" + oda + "/events";

        soket.send("SUBSCRIBE", "id:1", olaylar);
        soket.send("SUBSCRIBE", "id:2", "destination:/user/queue/errors");
        soket.send("SUBSCRIBE", "id:3", olaylar);
        soket.send("UNSUBSCRIBE", "id:3");
        soket.send("SUBSCRIBE", "id:4", "destination:/app/rooms/" + oda + "/state");
        assertThat(soket.awaitFrame()).startsWith("MESSAGE").contains("PRESENCE_CHANGED");
        assertThat(soket.awaitFrame()).startsWith("MESSAGE").contains("\"phase\"");
        soket.send("SUBSCRIBE", "id:5", olaylar);

        assertThat(soket.awaitFrame()).startsWith("ERROR").contains("message:" + ABONELIK_SINIRI);
        soket.awaitClosed();
    }

    private RawSocket soket() {
        RawSocket soket = new RawSocket(istemci.url());
        soketler.add(soket);
        return soket;
    }

    // Sınır doluyken el sıkışma yapılmaz: açılıp kapatılan bağlantı da sunucuda bir süre yer tutardı.
    private void refusedAtTheHandshake() {
        String cevap = RealtimeIT.handshake(port);

        assertThat(cevap).startsWith("HTTP/1.1 503")
                .contains("\"status\":503", "\"message\":\"Bağlantı sınırı aşıldı\"", "\"path\":\"/ws\"");
    }

    private void awaitReleased() {
        awaitConnectionCount(0);
        // Zamanlayıcı, bağlantı sayımdan çıktıktan hemen sonra iptal edilir.
        Instant son = Instant.now().plusSeconds(RealtimeClient.BEKLEME_SANIYE);
        while (defter.timerCount() != 0 && Instant.now().isBefore(son)) {
            Thread.onSpinWait();
        }
        assertThat(defter.timerCount()).isZero();
    }

    private void awaitConnectionCount(int beklenen) {
        Instant son = Instant.now().plusSeconds(RealtimeClient.BEKLEME_SANIYE);
        while (defter.connectionCount() != beklenen && Instant.now().isBefore(son)) {
            Thread.onSpinWait();
        }
        assertThat(defter.connectionCount()).isEqualTo(beklenen);
    }
}
