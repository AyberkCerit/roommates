package com.roommates.room;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.http.HttpMethod.GET;
import static org.springframework.http.HttpMethod.POST;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationContext;
import org.springframework.http.HttpStatus;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.roommates.support.AbstractIT;
import com.roommates.support.CapturedLogs;
import com.roommates.support.RoomLock;
import com.roommates.support.TestUsers.TestUser;

/**
 * Zamanlanmış temizlik testlerde kapalıdır. Saat geçmişte sabittir, böylece yalnız bu testin açtığı odalar
 * süresi dolmuş sayılır ve silinen sayı kesindir.
 */
@MockitoSpyBean(types = RoomRepository.class)
class InactiveRoomCleanerIT extends AbstractIT {
    private static final Instant SIMDI = Instant.parse("2001-06-30T03:30:00Z");

    private ApplicationContext baglam;
    private RoomRepository odaDeposu;
    private InactiveRoomCleaner temizleyici;
    private TestUser sahip;

    @BeforeEach
    void hazirla(ApplicationContext baglam) {
        this.baglam = baglam;
        odaDeposu = baglam.getBean(RoomRepository.class);
        temizleyici = temizleyici(SIMDI, 30);
        sahip = users.create();
    }

    @Test
    void roomsOlderThanTheLimit_areDeleted_andTheNumberIsLogged() {
        Long eski = oda(31);
        Long yeni = oda(29);

        try (CapturedLogs gunluk = new CapturedLogs(InactiveRoomCleaner.class.getName())) {
            assertThat(temizleyici.clean()).isEqualTo(1);

            assertThat(gunluk.messages()).singleElement().asString().contains("1 oda");
        }
        assertThat(durum(eski)).isEqualTo(404);
        assertThat(durum(yeni)).isEqualTo(200);
        assertThat(temizleyici.clean()).isZero();
    }

    @Test
    void anOldRoomWithAFreshMessage_stays() {
        Long oda = rooms.create(sahip, RoomType.WATCH, RoomVisibility.PUBLIC, 5);
        rooms.setLastActivity(oda, Instant.now().minus(Duration.ofDays(40)));
        assertThat(send(POST, sahip, "/api/rooms/" + oda + "/messages", "{\"content\": \"Buradayız\"}"))
                .hasStatus(HttpStatus.CREATED);

        temizleyici(Instant.now(), 30).clean();

        assertThat(durum(oda)).isEqualTo(200);
    }

    @Test
    void aFailingRoom_doesNotStopTheOthers() {
        Long hatali = oda(40);
        Long digeri = oda(40);
        doAnswer(cagri -> {
            if (cagri.<Room>getArgument(0).getId().equals(hatali)) {
                throw new IllegalStateException("gizli ileti");
            }
            return cagri.callRealMethod();
        }).when(odaDeposu).delete(any());

        try (CapturedLogs gunluk = new CapturedLogs(InactiveRoomCleaner.class.getName())) {
            assertThat(temizleyici.clean()).isEqualTo(1);

            assertThat(gunluk.messages()).hasSize(2);
            assertThat(gunluk.messages().get(0)).contains("id=" + hatali)
                    .doesNotContain("gizli").doesNotContain("Test Odası");
            assertThat(gunluk.messages().get(1)).contains("1 oda");
        }
        assertThat(durum(hatali)).isEqualTo(200);
        assertThat(durum(digeri)).isEqualTo(404);
        rooms.setLastActivity(hatali, SIMDI);
    }

    /** Süre oda kilidi altında yeniden denetlenir. */
    @Test
    void activityThatArrivesBeforeTheLock_keepsTheRoom() throws Exception {
        Long oda = oda(40);
        TransactionTemplate islem = new TransactionTemplate(baglam.getBean(PlatformTransactionManager.class));

        CompletableFuture<Integer> bekleyen = RoomLock.whileRequestWaits(odaDeposu, islem, oda,
                temizleyici::clean, () -> rooms.setLastActivity(oda, SIMDI));

        assertThat(bekleyen.get(30, TimeUnit.SECONDS)).isZero();
        assertThat(durum(oda)).isEqualTo(200);
    }

    @Test
    void aLimitBelowOneDay_stopsTheStart() {
        assertThatThrownBy(() -> temizleyici(SIMDI, 0))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("roommates.rooms.inactive-days");
    }

    private InactiveRoomCleaner temizleyici(Instant simdi, int gun) {
        return new InactiveRoomCleaner(odaDeposu, baglam.getBean(RoomDeletionService.class),
                Clock.fixed(simdi, ZoneOffset.UTC), gun);
    }

    /** Son etkinliği sabit saatten {@code gunOnce} gün önce olan oda. */
    private Long oda(int gunOnce) {
        Long oda = rooms.create(sahip, RoomType.WATCH, RoomVisibility.PUBLIC, 5);
        rooms.setLastActivity(oda, SIMDI.minus(Duration.ofDays(gunOnce)));
        return oda;
    }

    private int durum(Long oda) {
        return send(GET, sahip, "/api/rooms/" + oda, null).getResponse().getStatus();
    }
}
