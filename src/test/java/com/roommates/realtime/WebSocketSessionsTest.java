package com.roommates.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CyclicBarrier;

import jakarta.websocket.Session;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.messaging.simp.SimpMessageHeaderAccessor;
import org.springframework.messaging.simp.SimpMessageType;
import org.springframework.messaging.simp.broker.SimpleBrokerMessageHandler;
import org.springframework.messaging.support.ExecutorSubscribableChannel;
import org.springframework.messaging.support.MessageBuilder;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketHandler;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.adapter.NativeWebSocketSession;

import com.roommates.common.event.RoomEvent;
import com.roommates.common.event.RoomEventType;
import com.roommates.room.RoomAccess;

class WebSocketSessionsTest {
    private final WebSocketSessions defter =
            new WebSocketSessions(Clock.systemUTC(), Duration.ofMinutes(1), 1, 1, 1, 1, Duration.ZERO, olay -> { });
    private final WebSocketHandler alttaki = mock(WebSocketHandler.class);
    private final WebSocketHandler isleyici = defter.decorate(alttaki);

    @AfterEach
    void kapat() {
        defter.shutdown();
    }

    // El sıkışmadaki ön denetimi aynı anda geçenleri bu sayım durdurur.
    @Test
    void connectionBeyondTheLimit_isClosedAndNeverReachesTheStompHandler() throws Exception {
        WebSocketSession birinci = oturum("1");
        WebSocketSession ikinci = oturum("2");

        isleyici.afterConnectionEstablished(birinci);
        isleyici.afterConnectionEstablished(ikinci);
        isleyici.afterConnectionClosed(ikinci, CloseStatus.POLICY_VIOLATION);

        verify(ikinci).close(CloseStatus.POLICY_VIOLATION.withReason(WebSocketSessions.SINIR_DOLU));
        verify(alttaki).afterConnectionEstablished(any());
        verify(alttaki, never()).afterConnectionClosed(any(), any());
        assertThat(defter.connectionCount()).isEqualTo(1);

        isleyici.afterConnectionClosed(birinci, CloseStatus.NORMAL);
        assertThat(defter.connectionCount()).isZero();
        assertThat(defter.timerCount()).isZero();
    }

    // Kapatılmasına karar verilen soket, arabellekleriyle birlikte bırakılana kadar kullanıcının yerini tutar.
    @Test
    void placeOfAUser_isFreedOnlyWhenTheConnectionIsReleased() throws Exception {
        WebSocketSessions ikiYerli =
                new WebSocketSessions(Clock.systemUTC(), Duration.ofMinutes(1), 3, 3, 1, 1, Duration.ZERO, olay -> { });
        WebSocketHandler sayan = ikiYerli.decorate(alttaki);
        WebSocketSession eski = oturum("1");
        sayan.afterConnectionEstablished(eski);
        sayan.afterConnectionEstablished(oturum("2"));
        ikiYerli.authenticate("1", 7L, Instant.now().plusSeconds(60));

        ikiYerli.closeForUser(7L);

        assertThatThrownBy(() -> ikiYerli.authenticate("2", 7L, Instant.now().plusSeconds(60)))
                .isInstanceOf(StompRefusedException.class);
        sayan.afterConnectionClosed(eski, CloseStatus.POLICY_VIOLATION);
        ikiYerli.authenticate("2", 7L, Instant.now().plusSeconds(60));
        ikiYerli.shutdown();
    }

    // Tomcat, kapattığı soketi istemci cevap verene ya da süre dolana kadar tutar.
    @Test
    void connectionClosedByTheServer_countsInTheTotalForAWhileLonger() throws Exception {
        WebSocketSessions tekYerli =
                new WebSocketSessions(Clock.systemUTC(), Duration.ofMillis(200), 1, 1, 1, 1, Duration.ofSeconds(2),
                        olay -> { });
        WebSocketHandler sayan = tekYerli.decorate(alttaki);
        NativeWebSocketSession sessiz = mock(NativeWebSocketSession.class);
        when(sessiz.getId()).thenReturn("1");
        Session tomcat = mock(Session.class);
        Map<String, Object> ozellikler = new HashMap<>();
        when(tomcat.getUserProperties()).thenReturn(ozellikler);
        when(sessiz.getNativeSession(Session.class)).thenReturn(tomcat);
        sayan.afterConnectionEstablished(sessiz);
        assertThat(ozellikler).containsEntry("org.apache.tomcat.websocket.SESSION_CLOSE_TIMEOUT", 5_000L)
                .containsEntry("org.apache.tomcat.websocket.BLOCKING_SEND_TIMEOUT", 5_000L);

        // Bağlanma süresi dolar, sunucu kapatır, Tomcat kapanışı bildirir.
        verify(sessiz, timeout(5_000)).close(CloseStatus.POLICY_VIOLATION);
        sayan.afterConnectionClosed(sessiz, CloseStatus.POLICY_VIOLATION);

        assertThat(tekYerli.connectionCount()).isZero();
        assertThat(tekYerli.isFull()).isTrue();
        Instant son = Instant.now().plusSeconds(10);
        while (tekYerli.isFull() && Instant.now().isBefore(son)) {
            Thread.onSpinWait();
        }
        assertThat(tekYerli.isFull()).isFalse();
        tekYerli.shutdown();
    }

    // Yoksa bir üye, soketlerini açıp ayrılıp yeniden katılarak toplam sınırı saniyeler içinde doldururdu.
    @Test
    void userKeepsThePlaceOfAServerClosedSocket_asLongAsTheTotalDoes() throws Exception {
        WebSocketSessions sinirli = new WebSocketSessions(Clock.systemUTC(), Duration.ofMinutes(1), 10, 10, 2, 1,
                Duration.ofSeconds(1), olay -> { });
        WebSocketHandler sayan = sinirli.decorate(alttaki);
        List<WebSocketSession> eskiler = List.of(baglan(sinirli, sayan, "1"), baglan(sinirli, sayan, "2"));

        sinirli.closeForUser(7L);
        for (WebSocketSession eski : eskiler) {
            verify(eski, timeout(5_000)).close(CloseStatus.POLICY_VIOLATION);
            sayan.afterConnectionClosed(eski, CloseStatus.POLICY_VIOLATION);
        }
        sayan.afterConnectionEstablished(oturum("3"));

        assertThatThrownBy(() -> sinirli.authenticate("3", 7L, Instant.now().plusSeconds(60)))
                .isInstanceOf(StompRefusedException.class);
        Instant son = Instant.now().plusSeconds(10);
        while (sinirli.timerCount() > 1 && Instant.now().isBefore(son)) {
            Thread.onSpinWait();
        }
        sinirli.authenticate("3", 7L, Instant.now().plusSeconds(60));
        sinirli.shutdown();
    }

    @Test
    void userKickedWithAFewTabs_connectsAgainAtOnce_andAClientCloseFreesThePlaceAtOnce() throws Exception {
        WebSocketSessions sinirli = new WebSocketSessions(Clock.systemUTC(), Duration.ofMinutes(1), 10, 10, 3, 1,
                Duration.ofMinutes(1), olay -> { });
        WebSocketHandler sayan = sinirli.decorate(alttaki);
        List<WebSocketSession> sekmeler = List.of(baglan(sinirli, sayan, "1"), baglan(sinirli, sayan, "2"));
        sinirli.closeForUser(7L);
        for (WebSocketSession sekme : sekmeler) {
            verify(sekme, timeout(5_000)).close(CloseStatus.POLICY_VIOLATION);
            sayan.afterConnectionClosed(sekme, CloseStatus.POLICY_VIOLATION);
        }

        // İki yer bekliyor, üçüncüsü boş: yeni sekme hemen açılır ve kendisi kapatınca yeri hemen boşalır.
        for (int i = 3; i < 6; i++) {
            sayan.afterConnectionClosed(baglan(sinirli, sayan, String.valueOf(i)), CloseStatus.NORMAL);
        }
        sinirli.shutdown();
    }

    private static WebSocketSession baglan(WebSocketSessions defter, WebSocketHandler sayan, String id)
            throws Exception {
        WebSocketSession oturum = oturum(id);
        sayan.afterConnectionEstablished(oturum);
        defter.authenticate(id, 7L, Instant.now().plusSeconds(60));
        defter.accept(id);
        return oturum;
    }

    // Abonelik, bırakma ve kapanış aynı anda: durum değişimleri dönüşümlü yayınlanır ve geriye kayıt kalmaz.
    @Test
    void presence_staysConsistent_whenSubscribeUnsubscribeAndCloseRace() throws Exception {
        List<PresenceChange> degisimler = Collections.synchronizedList(new ArrayList<>());
        WebSocketSessions cokYerli = new WebSocketSessions(Clock.systemUTC(), Duration.ofMinutes(1), 100, 100, 100,
                10, Duration.ZERO, olay -> degisimler.add((PresenceChange) olay));
        WebSocketHandler sayan = cokYerli.decorate(alttaki);
        for (int tur = 0; tur < 2_000; tur++) {
            WebSocketSession birinci = oturum("a" + tur);
            WebSocketSession ikinci = oturum("b" + tur);
            for (WebSocketSession yeni : List.of(birinci, ikinci)) {
                sayan.afterConnectionEstablished(yeni);
                cokYerli.authenticate(yeni.getId(), 7L, Instant.now().plusSeconds(60));
                cokYerli.accept(yeni.getId());
            }
            cokYerli.subscribed(birinci.getId(), "1", 5L);
            List<Runnable> isler = new ArrayList<>(List.of(
                    () -> cokYerli.subscribed(ikinci.getId(), "1", 5L),
                    () -> {
                        cokYerli.unsubscribe(birinci.getId(), "1");
                        cokYerli.subscribed(birinci.getId(), "1", 5L);
                    },
                    () -> kapat(sayan, birinci),
                    () -> kapat(sayan, ikinci)));
            if (tur % 2 == 0) {
                isler.add(() -> cokYerli.closeForUser(7L));
            }
            CyclicBarrier baslangic = new CyclicBarrier(isler.size());
            List<Thread> calisanlar = isler.stream()
                    .map(is -> Thread.ofPlatform().start(() -> {
                        bekle(baslangic);
                        is.run();
                    }))
                    .toList();
            for (Thread calisan : calisanlar) {
                calisan.join();
            }

            assertThat(cokYerli.onlineUserIds(5L)).isEmpty();
        }

        assertThat(cokYerli.connectionCount()).isZero();
        for (int i = 0; i < degisimler.size(); i++) {
            assertThat(degisimler.get(i)).isEqualTo(new PresenceChange(5L, 7L, i % 2 == 0));
        }
        assertThat(degisimler).hasSizeGreaterThan(0).matches(liste -> liste.size() % 2 == 0);
        cokYerli.shutdown();
    }

    // Soket henüz bırakılmamış (Tomcat kapanışı bildirmemiş) olsa da erişimi biten kişi çevrimiçi değildir.
    @Test
    void presenceEnds_whenTheServerDecidesToClose_notWhenTheSocketIsGone() throws Exception {
        List<PresenceChange> degisimler = new ArrayList<>();
        WebSocketSessions yeni = new WebSocketSessions(Clock.systemUTC(), Duration.ofMinutes(1), 3, 3, 3, 5,
                Duration.ZERO, olay -> degisimler.add((PresenceChange) olay));
        yeni.decorate(alttaki).afterConnectionEstablished(oturum("1"));
        yeni.authenticate("1", 7L, Instant.now().plusSeconds(60));
        yeni.subscribed("1", "a", 5L);

        yeni.closeForUser(7L);

        assertThat(yeni.connectionCount()).isEqualTo(1);
        assertThat(yeni.onlineUserIds(5L)).isEmpty();
        yeni.subscribed("1", "b", 5L);
        assertThat(degisimler).containsExactly(new PresenceChange(5L, 7L, true), new PresenceChange(5L, 7L, false));
        yeni.shutdown();
    }

    // DISCONNECT'ten sonra Spring'in kendi kapatması bekletilir: istemci önce kapatırsa bu düzenli bir kapanıştır
    // ve yeri hemen boşalır.
    @Test
    void clientThatClosesAfterDisconnect_usesNoPlaceAfterwards() throws Exception {
        WebSocketSessions tekYerli = new WebSocketSessions(Clock.systemUTC(), Duration.ofMinutes(1), 1, 1, 1, 1,
                Duration.ofMinutes(1), olay -> { });
        WebSocketHandler sayan = tekYerli.decorate(alttaki);
        WebSocketSession oturum = oturum("1");
        sayan.afterConnectionEstablished(oturum);
        // Alttaki işleyiciye verilen sarmalayıcı, Spring'in kapatmayı çağırdığı nesnedir.
        ArgumentCaptor<WebSocketSession> sarmal = ArgumentCaptor.forClass(WebSocketSession.class);
        verify(alttaki).afterConnectionEstablished(sarmal.capture());
        tekYerli.authenticate("1", 7L, Instant.now().plusSeconds(60));
        tekYerli.accept("1");

        tekYerli.disconnecting("1");
        sarmal.getValue().close(CloseStatus.PROTOCOL_ERROR);
        verify(oturum, never()).close(any());
        sayan.afterConnectionClosed(oturum, CloseStatus.NORMAL);

        assertThat(tekYerli.isFull()).isFalse();
        assertThat(tekYerli.timerCount()).isZero();
        tekYerli.shutdown();
    }

    @Test
    void clientThatStaysAfterDisconnect_isClosedByTheServer_andThenHoldsItsPlace() throws Exception {
        WebSocketSessions tekYerli = new WebSocketSessions(Clock.systemUTC(), Duration.ofMinutes(1), 1, 1, 1, 1,
                Duration.ofMinutes(1), olay -> { });
        WebSocketHandler sayan = tekYerli.decorate(alttaki);
        WebSocketSession oturum = oturum("1");
        sayan.afterConnectionEstablished(oturum);
        tekYerli.authenticate("1", 7L, Instant.now().plusSeconds(60));
        tekYerli.accept("1");

        tekYerli.disconnecting("1");

        verify(oturum, timeout(5_000)).close(CloseStatus.NORMAL);
        sayan.afterConnectionClosed(oturum, CloseStatus.NORMAL);
        assertThat(tekYerli.isFull()).isTrue();
        tekYerli.shutdown();
    }

    // Bağlantı, aracı aboneliği kaydetmeden hemen önce bırakılırsa: Spring'in DISCONNECT'i geçmiştir, kayıt kalırdı.
    @Test
    void subscriptionRegisteredAfterTheConnectionIsGone_isRemovedFromTheBroker() throws Exception {
        ExecutorSubscribableChannel gelen = new ExecutorSubscribableChannel();
        SimpleBrokerMessageHandler araci = new SimpleBrokerMessageHandler(gelen, new ExecutorSubscribableChannel(),
                new ExecutorSubscribableChannel(), List.of("/topic"));
        araci.start();
        WebSocketSession oturum = oturum("1");
        isleyici.afterConnectionEstablished(oturum);
        defter.authenticate("1", 7L, Instant.now().plusSeconds(60));
        RoomAccess erisim = mock(RoomAccess.class);
        // Üyelik denetlenirken bağlantı bırakılır.
        when(erisim.requireMember(5L, 7L)).thenAnswer(cagri -> {
            isleyici.afterConnectionClosed(oturum, CloseStatus.NO_CLOSE_FRAME);
            return null;
        });
        gelen.addInterceptor(new RoomSubscriptionInterceptor(erisim, mock(PlatformTransactionManager.class), defter));

        SimpMessageHeaderAccessor abonelik = SimpMessageHeaderAccessor.create(SimpMessageType.SUBSCRIBE);
        abonelik.setSessionId("1");
        abonelik.setSubscriptionId("a");
        abonelik.setDestination("/topic/rooms/5/events");
        abonelik.setUser(new TestingAuthenticationToken("7", null));
        gelen.send(MessageBuilder.createMessage(new byte[0], abonelik.getMessageHeaders()));

        SimpMessageHeaderAccessor olay = SimpMessageHeaderAccessor.create(SimpMessageType.MESSAGE);
        olay.setDestination("/topic/rooms/5/events");
        assertThat(araci.getSubscriptionRegistry()
                .findSubscriptions(MessageBuilder.createMessage(new byte[0], olay.getMessageHeaders()))).isEmpty();
        assertThat(defter.onlineUserIds(5L)).isEmpty();
        araci.stop();
    }

    // Silinen odanın aboneleri kapatılırken o odaya "çevrimdışı" yayınlanmaz; öteki odalar etkilenmez.
    @Test
    void deletedRoom_endsSilently() throws Exception {
        List<PresenceChange> degisimler = new ArrayList<>();
        WebSocketSessions yeni = new WebSocketSessions(Clock.systemUTC(), Duration.ofMinutes(1), 3, 3, 3, 5,
                Duration.ZERO, olay -> degisimler.add((PresenceChange) olay));
        WebSocketHandler sayan = yeni.decorate(alttaki);
        WebSocketSession oturum = oturum("1");
        sayan.afterConnectionEstablished(oturum);
        yeni.authenticate("1", 7L, Instant.now().plusSeconds(60));
        yeni.subscribed("1", "a", 5L);
        yeni.subscribed("1", "b", 6L);

        yeni.roomDeleted(new RoomEvent(RoomEventType.ROOM_DELETED, 5L, Instant.now(), null));

        assertThat(yeni.onlineUserIds(5L)).isEmpty();
        sayan.afterConnectionClosed(oturum, CloseStatus.NORMAL);
        assertThat(degisimler).containsExactly(new PresenceChange(5L, 7L, true), new PresenceChange(6L, 7L, true),
                new PresenceChange(6L, 7L, false));
        yeni.shutdown();
    }

    private static void bekle(CyclicBarrier bariyer) {
        try {
            bariyer.await();
        } catch (Exception hata) {
            throw new AssertionError(hata);
        }
    }

    private static void kapat(WebSocketHandler sayan, WebSocketSession oturum) {
        try {
            sayan.afterConnectionClosed(oturum, CloseStatus.NORMAL);
        } catch (Exception hata) {
            throw new AssertionError(hata);
        }
    }

    private static WebSocketSession oturum(String id) {
        WebSocketSession oturum = mock(WebSocketSession.class);
        when(oturum.getId()).thenReturn(id);
        when(oturum.getAttributes()).thenReturn(Map.of());
        return oturum;
    }
}
