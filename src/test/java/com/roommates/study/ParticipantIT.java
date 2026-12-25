package com.roommates.study;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.HttpMethod.DELETE;
import static org.springframework.http.HttpMethod.GET;
import static org.springframework.http.HttpMethod.PATCH;
import static org.springframework.http.HttpMethod.POST;
import static org.springframework.http.HttpMethod.PUT;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import javax.sql.DataSource;

import jakarta.persistence.EntityManagerFactory;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.ApplicationContext;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.roommates.common.event.ParticipantsChanged;
import com.roommates.common.event.RoomEvent;
import com.roommates.common.event.RoomEventType;
import com.roommates.common.event.SessionChanged;
import com.roommates.room.RoomRepository;
import com.roommates.room.RoomRole;
import com.roommates.room.RoomType;
import com.roommates.room.RoomVisibility;
import com.roommates.support.AbstractIT;
import com.roommates.support.QueryCount;
import com.roommates.support.RoomLock;
import com.roommates.support.TestUsers.TestUser;

/** Zamanlanmış çalışma testlerde kapalıdır; {@code tick} elle çağrılır. */
@RecordApplicationEvents
@MockitoSpyBean(types = RoomRepository.class)
class ParticipantIT extends AbstractIT {
    private static final String YOL = "/api/study-sessions";
    private static final long OLMAYAN = 999_999_999L;
    private static final Instant ESKI = Instant.parse("2026-12-01T10:00:00Z");

    private ApplicationContext baglam;
    private RoomRepository odaDeposu;
    private JdbcTemplate veritabani;
    private TransactionTemplate islem;
    private StudyTimerRegistry defter;
    private StudyTicker ticker;

    private TestUser sahip;
    private TestUser uye;
    private Long oda;

    @BeforeEach
    void hazirla(ApplicationContext baglam) {
        this.baglam = baglam;
        odaDeposu = baglam.getBean(RoomRepository.class);
        veritabani = new JdbcTemplate(baglam.getBean(DataSource.class));
        islem = new TransactionTemplate(baglam.getBean(PlatformTransactionManager.class));
        defter = baglam.getBean(StudyTimerRegistry.class);
        ticker = baglam.getBean(StudyTicker.class);
        sahip = users.create();
        uye = users.create();
        oda = calismaOdasi();
    }

    @Test
    void join_returnsCreatedWithLocation_andRepeatingItChangesNothing(ApplicationEvents olaylar) {
        Long oturum = olustur(oda);

        MvcTestResult ilk = katil(uye, oturum);
        assertThat(ilk).hasStatus(HttpStatus.CREATED);
        assertThat(ilk.getResponse().getHeader(HttpHeaders.LOCATION))
                .endsWith(yol(oturum) + "/participants/" + uye.id());
        assertThat(((Number) read(ilk, "$.userId")).longValue()).isEqualTo(uye.id());
        assertThat((String) read(ilk, "$.username")).isEqualTo(uye.username());
        assertThat((String) read(ilk, "$.status")).isEqualTo("ACTIVE");
        assertThat((String) read(ilk, "$.leftAt")).isNull();

        MvcTestResult ikinci = katil(uye, oturum);
        assertThat(ikinci).hasStatus(HttpStatus.OK);
        assertThat((String) read(ikinci, "$.joinedAt")).isEqualTo(read(ilk, "$.joinedAt"));
        assertThat(satirSayisi(oturum, uye)).isEqualTo(1);
        assertThat(govdeler(olaylar, RoomEventType.PARTICIPANTS_CHANGED, oda))
                .containsExactly(new ParticipantsChanged(oturum, uye.id()));

        MvcTestResult okunan = send(GET, sahip, katilimci(oturum, uye), null);
        assertThat(okunan).hasStatus(HttpStatus.OK);
        assertThat((String) read(okunan, "$.joinedAt")).isEqualTo(read(ilk, "$.joinedAt"));
        assertThat(send(GET, sahip, katilimci(oturum, sahip), null)).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void outsiders_andMissingRecords() {
        Long oturum = olustur(oda);
        for (TestUser yabanci : List.of(users.create(), users.admin())) {
            assertThat(katil(yabanci, oturum)).hasStatus(HttpStatus.FORBIDDEN);
            assertThat(send(GET, yabanci, yol(oturum) + "/participants", null)).hasStatus(HttpStatus.FORBIDDEN);
            assertThat(send(GET, yabanci, katilimci(oturum, uye), null)).hasStatus(HttpStatus.FORBIDDEN);
            assertThat(ayril(yabanci, oturum, yabanci)).hasStatus(HttpStatus.FORBIDDEN);
        }
        assertThat(katil(uye, OLMAYAN)).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(send(GET, uye, yol(OLMAYAN) + "/participants", null)).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(ayril(uye, OLMAYAN, uye)).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void leave_onlyOneself() {
        Long oturum = olustur(oda);
        assertThat(katil(uye, oturum)).hasStatus(HttpStatus.CREATED);

        assertThat(ayril(sahip, oturum, uye)).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(ayril(sahip, oturum, sahip)).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(ayril(uye, oturum, uye)).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(ayril(uye, oturum, uye)).hasStatus(HttpStatus.NOT_FOUND);
        assertThat((String) read(send(GET, uye, katilimci(oturum, uye), null), "$.status")).isEqualTo("LEFT");
    }

    @Test
    void list_hasOneEntryPerUser_andThePhaseOnlyWhileRunning() {
        Long oturum = olustur(oda);
        assertThat(katil(uye, oturum)).hasStatus(HttpStatus.CREATED);
        assertThat(katil(sahip, oturum)).hasStatus(HttpStatus.CREATED);
        assertThat(ayril(uye, oturum, uye)).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(ayril(sahip, oturum, sahip)).hasStatus(HttpStatus.NO_CONTENT);
        String ikinciKatilim = read(katil(uye, oturum), "$.joinedAt");

        MvcTestResult planli = liste(oturum);
        assertThat(planli).hasStatus(HttpStatus.OK);
        assertThat((Object) read(planli, "$.phase")).isNull();
        assertThat((List<String>) read(planli, "$.participants[*].username"))
                .containsExactly(uye.username(), sahip.username());
        assertThat((List<String>) read(planli, "$.participants[*].status")).containsExactly("ACTIVE", "LEFT");
        assertThat((String) read(planli, "$.participants[0].joinedAt")).isEqualTo(ikinciKatilim);
        assertThat((String) read(planli, "$.participants[0].leftAt")).isNull();
        assertThat((String) read(planli, "$.participants[1].leftAt")).isNotNull();
        assertThat((String) read(planli, "$.participants[0].displayName")).isNotBlank();

        baslat(oturum);
        MvcTestResult calisan = liste(oturum);
        assertThat((String) read(calisan, "$.phase.kind")).isEqualTo("FOCUS");
        assertThat((Integer) read(calisan, "$.phase.round")).isEqualTo(1);
        assertThat((Integer) read(calisan, "$.phase.remainingSeconds")).isBetween(1, 1500);
    }

    @Test
    void list_hasNoQueryPerPerson() {
        Long oturum = olustur(oda);
        katil(uye, oturum);
        EntityManagerFactory fabrika = baglam.getBean(EntityManagerFactory.class);
        long tekKisi = QueryCount.during(fabrika, () -> assertThat(liste(oturum)).hasStatus(HttpStatus.OK));

        for (int i = 0; i < 4; i++) {
            TestUser yeni = users.create();
            rooms.addMember(oda, yeni, RoomRole.MEMBER);
            katil(yeni, oturum);
        }

        assertThat(QueryCount.during(fabrika, () -> assertThat(liste(oturum)).hasStatus(HttpStatus.OK)))
                .isEqualTo(tekKisi);
    }

    @Test
    void secondRunningSessionInARoom_isAConflict() {
        Long birinci = olustur(oda);
        Long ikinci = olustur(oda);
        baslat(birinci);

        assertThat(send(PATCH, sahip, yol(ikinci), "{\"status\": \"RUNNING\"}")).hasStatus(HttpStatus.CONFLICT);
        assertThat(send(PUT, sahip, yol(ikinci), govde(25, 5, 4, "RUNNING"))).hasStatus(HttpStatus.CONFLICT);
        assertThat((String) read(send(GET, sahip, yol(ikinci), null), "$.status")).isEqualTo("PLANNED");
        // Başka odanın oturumu etkilenmez.
        baslat(olustur(calismaOdasi()));
        assertThat(send(PATCH, sahip, yol(birinci), "{\"status\": \"FINISHED\"}")).hasStatus(HttpStatus.OK);
        baslat(ikinci);
    }

    @Test
    void parallelStarts_runOnlyOneSession() throws Exception {
        for (int tur = 0; tur < 5; tur++) {
            Long yeniOda = calismaOdasi();
            Long birinci = olustur(yeniOda);
            Long ikinci = olustur(yeniOda);

            List<Integer> durumlar = birlikte(
                    () -> send(PATCH, sahip, yol(birinci), "{\"status\": \"RUNNING\"}"),
                    () -> send(PATCH, sahip, yol(ikinci), "{\"status\": \"RUNNING\"}"));

            assertThat(durumlar).containsExactlyInAnyOrder(200, 409);
        }
    }

    @Test
    void finishedOrOverdueSession_cannotBeJoined() {
        Long biten = olustur(oda);
        baslat(biten);
        assertThat(send(PATCH, sahip, yol(biten), "{\"status\": \"FINISHED\"}")).hasStatus(HttpStatus.OK);
        assertThat(katil(uye, biten)).hasStatus(HttpStatus.BAD_REQUEST);

        // Süresi dolmuş ama henüz kapatılmamış oturum.
        Long suresiDolan = olustur(oda);
        baslat(suresiDolan);
        baslangiciGeriAl(suresiDolan, Duration.ofHours(3));
        assertThat(katil(uye, suresiDolan)).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void joiningAnotherSession_leavesTheFirstOne(ApplicationEvents olaylar) {
        Long ilkOturum = olustur(oda);
        Long digerOda = calismaOdasi();
        Long digerOturum = olustur(digerOda);
        assertThat(katil(uye, ilkOturum)).hasStatus(HttpStatus.CREATED);

        MvcTestResult gecis = katil(uye, digerOturum);

        assertThat(gecis).hasStatus(HttpStatus.CREATED);
        MvcTestResult eski = send(GET, uye, katilimci(ilkOturum, uye), null);
        assertThat((String) read(eski, "$.status")).isEqualTo("LEFT");
        assertThat((String) read(eski, "$.leftAt")).isEqualTo(read(gecis, "$.joinedAt"));
        assertThat(govdeler(olaylar, RoomEventType.PARTICIPANTS_CHANGED, oda))
                .containsExactly(new ParticipantsChanged(ilkOturum, uye.id()),
                        new ParticipantsChanged(ilkOturum, uye.id()));
        assertThat(govdeler(olaylar, RoomEventType.PARTICIPANTS_CHANGED, digerOda))
                .containsExactly(new ParticipantsChanged(digerOturum, uye.id()));
        assertThat(aktifSayisi(uye)).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void parallelJoinsOfOneUser_leaveExactlyOneActiveRow(boolean ayniOda) throws Exception {
        for (int tur = 0; tur < 5; tur++) {
            TestUser kisi = users.create();
            Long birinciOda = calismaOdasi();
            Long ikinciOda = ayniOda ? birinciOda : calismaOdasi();
            rooms.addMember(birinciOda, kisi, RoomRole.MEMBER);
            if (!ayniOda) {
                rooms.addMember(ikinciOda, kisi, RoomRole.MEMBER);
            }
            Long birinci = olustur(birinciOda);
            Long ikinci = olustur(ikinciOda);

            List<Integer> durumlar = birlikte(() -> katil(kisi, birinci), () -> katil(kisi, ikinci));

            assertThat(durumlar).contains(201).allMatch(durum -> durum == 201 || durum == 409);
            assertThat(aktifSayisi(kisi)).isEqualTo(1);
        }
    }

    /** İlk okumadan sonra başka odada katılım oluşursa o odanın kilidi artık alınamaz. */
    @Test
    void participationThatAppearedWhileWaiting_isAConflict() throws Exception {
        Long digerOda = calismaOdasi();
        Long digerOturum = olustur(digerOda);
        Long oturum = olustur(oda);

        CompletableFuture<MvcTestResult> bekleyen = RoomLock.whileRequestWaits(odaDeposu, islem, oda,
                () -> katil(uye, oturum),
                () -> veritabani.update("INSERT INTO study_participants (session_id, user_id, joined_at) "
                        + "VALUES (?, ?, UTC_TIMESTAMP(6))", digerOturum, uye.id()));

        MvcTestResult sonuc = bekleyen.get(30, TimeUnit.SECONDS);
        assertThat(sonuc).hasStatus(HttpStatus.CONFLICT);
        assertThat((String) read(sonuc, "$.message")).contains("yeniden deneyin");
        assertThat(aktifSayisi(uye)).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"LEFT", "REMOVED"})
    void leavingTheRoom_endsTheParticipation(String neden, ApplicationEvents olaylar) {
        Long oturum = olustur(oda);
        assertThat(katil(uye, oturum)).hasStatus(HttpStatus.CREATED);

        TestUser yapan = neden.equals("LEFT") ? uye : sahip;
        assertThat(send(DELETE, yapan, "/api/rooms/" + oda + "/members/" + uye.id(), null))
                .hasStatus(HttpStatus.NO_CONTENT);

        assertThat(aktifSayisi(uye)).isZero();
        assertThat((String) read(liste(oturum), "$.participants[0].status")).isEqualTo("LEFT");
        assertThat(govdeler(olaylar, RoomEventType.PARTICIPANTS_CHANGED, oda))
                .containsExactly(new ParticipantsChanged(oturum, uye.id()),
                        new ParticipantsChanged(oturum, uye.id()));
    }

    @Test
    void deletedAccount_removesItsParticipation() {
        Long oturum = olustur(oda);
        assertThat(katil(uye, oturum)).hasStatus(HttpStatus.CREATED);

        assertThat(send(DELETE, users.admin(), "/api/users/" + uye.id(), null)).hasStatus(HttpStatus.NO_CONTENT);

        assertThat(satirSayisi(oturum, uye)).isZero();
    }

    @Test
    void joiningAndLeaving_areNotActivity() {
        Long oturum = olustur(oda);
        rooms.setLastActivity(oda, ESKI);

        katil(uye, oturum);
        ayril(uye, oturum, uye);

        assertThat(rooms.lastActivity(oda)).isEqualTo(ESKI);
    }

    @ParameterizedTest
    @ValueSource(strings = {"PUT", "PATCH"})
    void durationsAndRounds_changeOnlyWhilePlanned(String metot) {
        Long oturum = olustur(oda);
        assertThat(degistir(metot, oturum, 30, 10, 2, "PLANNED")).hasStatus(HttpStatus.OK);
        // Başlatan istek süreleri de değiştirebilir; zamanlayıcı yeni değerleri kullanır.
        assertThat(degistir(metot, oturum, 1, 1, 1, "RUNNING")).hasStatus(HttpStatus.OK);
        for (String durum : List.of("RUNNING", "FINISHED")) {
            if (durum.equals("FINISHED")) {
                assertThat(degistir(metot, oturum, 1, 1, 1, "FINISHED")).hasStatus(HttpStatus.OK);
            }
            assertThat(degistir(metot, oturum, 2, 1, 1, durum)).hasStatus(HttpStatus.BAD_REQUEST);
            assertThat(degistir(metot, oturum, 1, 2, 1, durum)).hasStatus(HttpStatus.BAD_REQUEST);
            assertThat(degistir(metot, oturum, 1, 1, 2, durum)).hasStatus(HttpStatus.BAD_REQUEST);
            assertThat(degistir(metot, oturum, 1, 1, 1, durum)).hasStatus(HttpStatus.OK);
            assertThat(send(PATCH, sahip, yol(oturum), "{\"title\": \"Yeni " + durum + "\"}"))
                    .hasStatus(HttpStatus.OK);
        }
        MvcTestResult son = send(GET, sahip, yol(oturum), null);
        assertThat((Integer) read(son, "$.focusMinutes")).isEqualTo(1);
    }

    @Test
    void onlyUnfinishedSessions_canBeDeleted() {
        Long planli = olustur(oda);
        assertThat(katil(uye, planli)).hasStatus(HttpStatus.CREATED);
        assertThat(send(DELETE, sahip, yol(planli), null)).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(aktifSayisi(uye)).isZero();

        Long calisan = olustur(oda);
        baslat(calisan);
        assertThat(send(DELETE, sahip, yol(calisan), null)).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(kayitli(calisan)).isFalse();

        Long biten = olustur(oda);
        baslat(biten);
        send(PATCH, sahip, yol(biten), "{\"status\": \"FINISHED\"}");
        assertThat(send(DELETE, sahip, yol(biten), null)).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(send(GET, sahip, yol(biten), null)).hasStatus(HttpStatus.OK);
    }

    @Test
    void finishingByHand_endsParticipations_neverLaterThanTheScheduledEnd() {
        Long oturum = olustur(oda);
        baslat(oturum);
        assertThat(katil(uye, oturum)).hasStatus(HttpStatus.CREATED);
        Instant once = Instant.now().truncatedTo(ChronoUnit.MICROS);

        MvcTestResult biten = send(PATCH, sahip, yol(oturum), "{\"status\": \"FINISHED\"}");

        Instant bitis = Instant.parse(read(biten, "$.finishedAt"));
        assertThat(bitis).isBetween(once, Instant.now());
        assertThat((String) read(liste(oturum), "$.participants[0].leftAt")).isEqualTo(read(biten, "$.finishedAt"));
        assertThat(kayitli(oturum)).isFalse();

        Long gecKalan = olustur(oda);
        baslat(gecKalan);
        baslangiciGeriAl(gecKalan, Duration.ofHours(3));
        MvcTestResult gec = send(PATCH, sahip, yol(gecKalan), "{\"status\": \"FINISHED\"}");
        assertThat(Instant.parse(read(gec, "$.finishedAt")))
                .isEqualTo(Instant.parse(read(gec, "$.startedAt")).plus(Duration.ofMinutes(115)));
    }

    @Test
    void ticker_finishesOnTime(ApplicationEvents olaylar) {
        Long oturum = olustur(oda);
        baslat(oturum);
        assertThat(katil(uye, oturum)).hasStatus(HttpStatus.CREATED);
        Instant baslangic = Instant.parse(read(send(GET, sahip, yol(oturum), null), "$.startedAt"));
        Instant bitis = baslangic.plus(Duration.ofMinutes(115));
        rooms.setLastActivity(oda, ESKI);

        ticker.tick(bitis.minusSeconds(1));
        assertThat((String) read(send(GET, sahip, yol(oturum), null), "$.status")).isEqualTo("RUNNING");
        long degisiklikler = olaylar.stream(RoomEvent.class)
                .filter(olay -> olay.type() == RoomEventType.SESSION_CHANGED && olay.roomId().equals(oda)).count();

        ticker.tick(bitis.plusSeconds(40));

        MvcTestResult biten = send(GET, sahip, yol(oturum), null);
        assertThat((String) read(biten, "$.status")).isEqualTo("FINISHED");
        assertThat(Instant.parse(read(biten, "$.finishedAt"))).isEqualTo(bitis);
        assertThat((Boolean) read(biten, "$.timerActive")).isFalse();
        assertThat(kayitli(oturum)).isFalse();
        MvcTestResult katilimcilar = liste(oturum);
        assertThat((Object) read(katilimcilar, "$.phase")).isNull();
        assertThat(Instant.parse(read(katilimcilar, "$.participants[0].leftAt"))).isEqualTo(bitis);
        List<Object> sonrakiler = govdeler(olaylar, RoomEventType.SESSION_CHANGED, oda);
        assertThat(sonrakiler).hasSize((int) degisiklikler + 1)
                .last().isEqualTo(new SessionChanged(oturum, SessionChanged.Kind.STUDY));
        // Otomatik bitiş etkinlik değildir (ODA-08).
        assertThat(rooms.lastActivity(oda)).isEqualTo(ESKI);
    }

    @Test
    void ticker_announcesEachPhaseOnce(ApplicationEvents olaylar) {
        Long oturum = olustur(oda);
        baslat(oturum);
        Instant baslangic = Instant.parse(read(send(GET, sahip, yol(oturum), null), "$.startedAt"));

        ticker.tick(baslangic.plusSeconds(1));
        ticker.tick(baslangic.plusSeconds(2));
        ticker.tick(baslangic.plusSeconds(1500));
        ticker.tick(baslangic.plusSeconds(1501));

        assertThat(govdeler(olaylar, RoomEventType.PHASE_CHANGED, oda)).containsExactly(
                new PhaseChanged(oturum, new StudyPhase(StudyPhase.Kind.FOCUS, 1, 1499)),
                new PhaseChanged(oturum, new StudyPhase(StudyPhase.Kind.BREAK, 1, 300)));
    }

    /** Kasım'dan kalan, bir odada birden çok RUNNING oturum: açılışta ticker'ın olağan yoluyla kapanır. */
    @Test
    void restart_finishesOverdueSessions(ApplicationEvents olaylar) {
        Long birinci = olustur(oda);
        Long ikinci = olustur(oda);
        Long suren = olustur(calismaOdasi());
        for (Long oturum : List.of(birinci, ikinci)) {
            veritabani.update("UPDATE study_sessions SET status = 'RUNNING', started_at = '2026-11-10 09:00:00' "
                    + "WHERE id = ?", oturum);
        }
        veritabani.update("UPDATE study_sessions SET status = 'RUNNING', "
                + "started_at = UTC_TIMESTAMP(6) - INTERVAL 1 MINUTE WHERE id = ?", suren);

        defter.init();
        ticker.tick();

        for (Long oturum : List.of(birinci, ikinci)) {
            MvcTestResult biten = send(GET, sahip, yol(oturum), null);
            assertThat((String) read(biten, "$.status")).isEqualTo("FINISHED");
            assertThat((String) read(biten, "$.finishedAt")).isEqualTo("2026-11-10T10:55:00Z");
        }
        assertThat(kayitli(suren)).isTrue();
        // Yeniden başlatmadan sonra süren evre yeniden duyurulmaz.
        assertThat(olaylar.stream(RoomEvent.class)
                .filter(olay -> olay.type() == RoomEventType.PHASE_CHANGED)
                .map(olay -> ((PhaseChanged) olay.payload()).sessionId()))
                .doesNotContain(suren);
    }

    @Test
    void rollback_doesNotRegisterTimer() {
        Long oturum = olustur(oda);

        islem.executeWithoutResult(durum -> {
            baslat(oturum);
            durum.setRollbackOnly();
        });
        assertThat(kayitli(oturum)).isFalse();

        baslat(oturum);
        assertThat(kayitli(oturum)).isTrue();
        islem.executeWithoutResult(durum -> {
            assertThat(send(PATCH, sahip, yol(oturum), "{\"status\": \"FINISHED\"}")).hasStatus(HttpStatus.OK);
            durum.setRollbackOnly();
        });
        assertThat(kayitli(oturum)).isTrue();
    }

    @Test
    void deletedRoom_leavesNoTimer() {
        Long oturum = olustur(oda);
        baslat(oturum);

        assertThat(send(DELETE, sahip, "/api/rooms/" + oda, null)).hasStatus(HttpStatus.NO_CONTENT);

        assertThat(kayitli(oturum)).isFalse();
    }

    @Test
    void staleTimer_doesNoHarm(ApplicationEvents olaylar) {
        Long planli = olustur(oda);
        defter.register(new TimerStarted(planli, oda, ESKI, 25, 5, 4));
        defter.register(new TimerStarted(OLMAYAN, oda, ESKI, 25, 5, 4));
        defter.register(new TimerStarted(OLMAYAN - 1, OLMAYAN, ESKI, 25, 5, 4));
        // Süresi sürüyor görünen ama satırı RUNNING olmayan kayıt evre duyurmaz.
        Long diger = olustur(oda);
        defter.register(new TimerStarted(diger, oda, Instant.now(), 25, 5, 4));

        ticker.tick();

        assertThat((String) read(send(GET, sahip, yol(planli), null), "$.status")).isEqualTo("PLANNED");
        assertThat(List.of(planli, OLMAYAN, OLMAYAN - 1, diger)).noneMatch(this::kayitli);
        assertThat(govdeler(olaylar, RoomEventType.PHASE_CHANGED, oda)).isEmpty();
    }

    /** Saat geri alınmışsa bitiş başlangıçtan, ayrılış katılıştan önce yazılmaz. */
    @Test
    void clockSetBack_neverProducesAnEndBeforeTheStart() {
        Long oturum = olustur(oda);
        baslat(oturum);
        assertThat(katil(uye, oturum)).hasStatus(HttpStatus.CREATED);
        ileriAl("study_sessions", "started_at", "id", oturum);
        ileriAl("study_participants", "joined_at", "session_id", oturum);

        assertThat(ayril(uye, oturum, uye)).hasStatus(HttpStatus.NO_CONTENT);
        MvcTestResult ayrilan = send(GET, sahip, katilimci(oturum, uye), null);
        assertThat((String) read(ayrilan, "$.leftAt")).isEqualTo(read(ayrilan, "$.joinedAt"));

        MvcTestResult biten = send(PATCH, sahip, yol(oturum), "{\"status\": \"FINISHED\"}");
        assertThat((String) read(biten, "$.finishedAt")).isEqualTo(read(biten, "$.startedAt"));
    }

    @Test
    void latestParticipation_isTheLastOneWritten_evenIfTheClockWentBack() {
        Long oturum = olustur(oda);
        assertThat(katil(uye, oturum)).hasStatus(HttpStatus.CREATED);
        ileriAl("study_participants", "joined_at", "session_id", oturum);
        assertThat(ayril(uye, oturum, uye)).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(katil(uye, oturum)).hasStatus(HttpStatus.CREATED);

        assertThat((String) read(send(GET, uye, katilimci(oturum, uye), null), "$.status")).isEqualTo("ACTIVE");
        assertThat((String) read(liste(oturum), "$.participants[0].status")).isEqualTo("ACTIVE");
    }

    /** İki kişi aynı iki oda arasında ters yönlerde geçer; kilitler artan sırada alındığı için deadlock olmaz. */
    @Test
    void usersMovingInOppositeDirections_bothSucceed() throws Exception {
        TestUser diger = users.create();
        Long digerOda = calismaOdasi();
        rooms.addMember(oda, diger, RoomRole.MEMBER);
        rooms.addMember(digerOda, diger, RoomRole.MEMBER);
        Long birinci = olustur(oda);
        Long ikinci = olustur(digerOda);
        assertThat(katil(uye, birinci)).hasStatus(HttpStatus.CREATED);
        assertThat(katil(diger, ikinci)).hasStatus(HttpStatus.CREATED);

        for (int tur = 0; tur < 10; tur++) {
            Long hedefUye = tur % 2 == 0 ? ikinci : birinci;
            Long hedefDiger = tur % 2 == 0 ? birinci : ikinci;
            assertThat(birlikte(() -> katil(uye, hedefUye), () -> katil(diger, hedefDiger)))
                    .containsExactly(201, 201);
        }
        assertThat(aktifSayisi(uye)).isEqualTo(1);
        assertThat(aktifSayisi(diger)).isEqualTo(1);
    }

    /** Hangisi önce gelirse gelsin biten oturumda açık katılım kalmaz. */
    @Test
    void joiningAgainstFinishing_leavesNoOpenRow() throws Exception {
        for (int tur = 0; tur < 10; tur++) {
            Long yeniOda = calismaOdasi();
            Long oturum = olustur(yeniOda);
            baslat(oturum);

            List<Integer> durumlar = birlikte(() -> katil(uye, oturum),
                    () -> send(PATCH, sahip, yol(oturum), "{\"status\": \"FINISHED\"}"));

            assertThat(durumlar.get(0)).isIn(201, 400);
            assertThat(durumlar.get(1)).isEqualTo(200);
            assertThat(aktifSayisi(uye)).isZero();
        }
    }

    private void ileriAl(String tablo, String sutun, String anahtar, Long deger) {
        veritabani.update("UPDATE " + tablo + " SET " + sutun + " = " + sutun + " + INTERVAL 1 HOUR WHERE "
                + anahtar + " = ?", deger);
    }

    private boolean kayitli(Long oturum) {
        return defter.timers().stream().anyMatch(kayit -> kayit.start().sessionId().equals(oturum));
    }

    private List<Object> govdeler(ApplicationEvents olaylar, RoomEventType tur, Long odaId) {
        return olaylar.stream(RoomEvent.class)
                .filter(olay -> olay.type() == tur && olay.roomId().equals(odaId))
                .map(RoomEvent::payload)
                .toList();
    }

    /** İki isteği aynı anda gönderir ve durum kodlarını döner. */
    private static List<Integer> birlikte(Supplier<MvcTestResult> biri, Supplier<MvcTestResult> digeri)
            throws Exception {
        CyclicBarrier kapi = new CyclicBarrier(2);
        List<CompletableFuture<Integer>> istekler = List.of(biri, digeri).stream()
                .map(istek -> CompletableFuture.supplyAsync(() -> {
                    try {
                        kapi.await(10, TimeUnit.SECONDS);
                    } catch (Exception hata) {
                        throw new IllegalStateException(hata);
                    }
                    return istek.get().getResponse().getStatus();
                }))
                .toList();
        return List.of(istekler.get(0).get(30, TimeUnit.SECONDS), istekler.get(1).get(30, TimeUnit.SECONDS));
    }

    private Long calismaOdasi() {
        Long yeni = rooms.create(sahip, RoomType.STUDY, RoomVisibility.PUBLIC, 10);
        rooms.addMember(yeni, uye, RoomRole.MEMBER);
        return yeni;
    }

    private Long olustur(Long odaId) {
        MvcTestResult sonuc = send(POST, sahip, YOL,
                "{\"title\": \"Ders\", \"roomId\": " + odaId + ", \"rounds\": 4}");
        assertThat(sonuc).hasStatus(HttpStatus.CREATED);
        return ((Number) read(sonuc, "$.id")).longValue();
    }

    private void baslat(Long oturum) {
        assertThat(send(PATCH, sahip, yol(oturum), "{\"status\": \"RUNNING\"}")).hasStatus(HttpStatus.OK);
    }

    private void baslangiciGeriAl(Long oturum, Duration sure) {
        veritabani.update("UPDATE study_sessions SET started_at = started_at - INTERVAL ? SECOND WHERE id = ?",
                sure.toSeconds(), oturum);
    }

    private MvcTestResult katil(TestUser kisi, Long oturum) {
        return send(POST, kisi, yol(oturum) + "/participants", null);
    }

    private MvcTestResult ayril(TestUser yapan, Long oturum, TestUser kimin) {
        return send(DELETE, yapan, katilimci(oturum, kimin), null);
    }

    private MvcTestResult liste(Long oturum) {
        return send(GET, sahip, yol(oturum) + "/participants", null);
    }

    private MvcTestResult degistir(String metot, Long oturum, int odak, int mola, int tur, String durum) {
        return send(metot.equals("PUT") ? PUT : PATCH, sahip, yol(oturum), govde(odak, mola, tur, durum));
    }

    private static String govde(int odak, int mola, int tur, String durum) {
        return "{\"title\": \"Ders\", \"focusMinutes\": " + odak + ", \"breakMinutes\": " + mola
                + ", \"rounds\": " + tur + ", \"status\": \"" + durum + "\"}";
    }

    private int satirSayisi(Long oturum, TestUser kisi) {
        return veritabani.queryForObject(
                "SELECT COUNT(*) FROM study_participants WHERE session_id = ? AND user_id = ?",
                Integer.class, oturum, kisi.id());
    }

    private int aktifSayisi(TestUser kisi) {
        return veritabani.queryForObject(
                "SELECT COUNT(*) FROM study_participants WHERE user_id = ? AND left_at IS NULL",
                Integer.class, kisi.id());
    }

    private static String yol(Long oturum) {
        return YOL + "/" + oturum;
    }

    private static String katilimci(Long oturum, TestUser kisi) {
        return yol(oturum) + "/participants/" + kisi.id();
    }
}
