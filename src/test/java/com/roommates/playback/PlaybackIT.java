package com.roommates.playback;

import static com.roommates.realtime.RealtimeClient.poll;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.springframework.http.HttpMethod.DELETE;
import static org.springframework.http.HttpMethod.GET;
import static org.springframework.http.HttpMethod.PATCH;
import static org.springframework.http.HttpMethod.POST;
import static org.springframework.http.HttpMethod.PUT;

import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import javax.sql.DataSource;

import com.jayway.jsonpath.JsonPath;

import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.roommates.RoomMatesApplication;
import com.roommates.common.error.ForbiddenOperationException;
import com.roommates.common.error.ResourceNotFoundException;
import com.roommates.playback.dto.PlaybackCommand;
import com.roommates.playback.dto.PlaybackResponse;
import com.roommates.realtime.RealtimeClient;
import com.roommates.realtime.RealtimeClient.Connection;
import com.roommates.realtime.RoomStateService;
import com.roommates.room.RoomRepository;
import com.roommates.room.RoomRole;
import com.roommates.room.RoomType;
import com.roommates.room.RoomVisibility;
import com.roommates.support.AbstractIT;
import com.roommates.support.RoomLock;
import com.roommates.support.TestUsers.TestUser;

/** Ortak oynatma: komutlar gerçek STOMP istemcisiyle gider, durum REST, abonelik ve yayından okunur. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(PlaybackIT.ClockConfig.class)
class PlaybackIT extends AbstractIT {
    private static final String HATALAR = "/user/queue/errors";
    private static final String YETKI_YOK = "Bu işlemi yalnız oda sahibi veya moderatör yapabilir";
    private static final String UYE_DEGIL = "Bu işlemi yalnız oda üyeleri yapabilir";

    @MockitoSpyBean
    private RoomRepository odaDeposu;

    @MockitoSpyBean
    private RoomStateService durumServisi;

    private ApplicationContext baglam;
    private TestClock saat;
    private JdbcTemplate veritabani;
    private RealtimeClient istemci;

    private TestUser sahip;
    private TestUser moderator;
    private TestUser uye;
    private Long oda;
    private Long video;

    @BeforeEach
    void hazirla(ApplicationContext baglam, @LocalServerPort int port) {
        this.baglam = baglam;
        saat = baglam.getBean(TestClock.class);
        veritabani = new JdbcTemplate(baglam.getBean(DataSource.class));
        istemci = new RealtimeClient(port);
        sahip = users.create();
        moderator = users.create();
        uye = users.create();
        oda = rooms.create(sahip, RoomType.WATCH, RoomVisibility.PRIVATE, 10);
        rooms.addMember(oda, moderator, RoomRole.MODERATOR);
        rooms.addMember(oda, uye, RoomRole.MEMBER);
        video = videoEkle(oda, sahip, "ilkVideo001");
    }

    @AfterEach
    void kapat() {
        istemci.close();
    }

    // --- Komutlar ve saat ---

    @Test
    void playFromTen_advancesWithTheClock_andStaysWherePaused() {
        Oturum oturum = baglan(moderator);

        String yuklendi = oturum.komut("{\"action\":\"LOAD\",\"videoId\":" + video + "}");
        assertThat((String) JsonPath.read(yuklendi, "$.type")).isEqualTo("PLAYBACK_CHANGED");
        assertThat((Integer) JsonPath.read(yuklendi, "$.payload.videoId")).isEqualTo(video.intValue());
        assertThat((String) JsonPath.read(yuklendi, "$.payload.youtubeVideoId")).isEqualTo("ilkVideo001");
        assertThat((Boolean) JsonPath.read(yuklendi, "$.payload.playing")).isFalse();
        assertThat(konum(yuklendi, "$.payload")).isZero();

        // Saat durursa ölçüm anı mikrosaniye ileri itilir; tam değer beklemek için komutlar arasında zaman geçer.
        saat.advance(Duration.ofSeconds(1));
        String oynuyor = oturum.komut("{\"action\":\"PLAY\",\"positionSeconds\":10}");
        assertThat((Boolean) JsonPath.read(oynuyor, "$.payload.playing")).isTrue();
        assertThat(konum(oynuyor, "$.payload")).isEqualTo(10);

        saat.advance(Duration.ofSeconds(5));
        PlaybackResponse okunan = durum(sahip);
        assertThat(okunan.positionSeconds()).isEqualTo(10);
        assertThat(Duration.between(okunan.measuredAt(), okunan.serverTime())).isEqualTo(Duration.ofSeconds(5));

        String durdu = oturum.komut("{\"action\":\"PAUSE\",\"positionSeconds\":999}");
        assertThat((Boolean) JsonPath.read(durdu, "$.payload.playing")).isFalse();
        assertThat(konum(durdu, "$.payload")).isEqualTo(15);

        saat.advance(Duration.ofSeconds(30));
        assertThat(durum(uye).positionSeconds()).isEqualTo(15);
        assertThat(durum(uye).playing()).isFalse();

        assertThat(konum(oturum.komut("{\"action\":\"PLAY\"}"), "$.payload")).isEqualTo(15);
        saat.advance(Duration.ofSeconds(1));
        saat.advance(Duration.ofSeconds(2));
        String atladi = oturum.komut("{\"action\":\"SEEK\",\"videoId\":" + video + ",\"positionSeconds\":100.5}");
        assertThat((Boolean) JsonPath.read(atladi, "$.payload.playing")).isTrue();
        assertThat(konum(atladi, "$.payload")).isEqualTo(100.5);
        assertThat(oturum.hatalar).isEmpty();
    }

    @Test
    void nothingLoaded_readsAsEmptyState() {
        var cevap = send(GET, uye, yol(oda), null);

        assertThat(cevap).hasStatusOk();
        assertThat((Object) read(cevap, "$.videoId")).isNull();
        assertThat((Object) read(cevap, "$.youtubeVideoId")).isNull();
        assertThat((Object) read(cevap, "$.measuredAt")).isNull();
        assertThat((Boolean) read(cevap, "$.playing")).isFalse();
        assertThat(((Number) read(cevap, "$.positionSeconds")).doubleValue()).isZero();
        assertThat(Instant.parse(read(cevap, "$.serverTime"))).isEqualTo(Instant.now(saat));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"action\":\"PLAY\"}", "{\"action\":\"PAUSE\"}", "{\"action\":\"SEEK\",\"positionSeconds\":3}"})
    void commandWithoutLoadedVideo_isRefused(String komut) {
        Oturum oturum = baglan(sahip);

        oturum.gonder(komut);

        oturum.hata(409, "Yüklü video yok");
        assertThat(satirSayisi()).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"PLAY", "PAUSE", "SEEK"})
    void commandMeantForAnotherVideo_isRefused(String islem) {
        Long baska = videoEkle(oda, sahip, "ikinciVid02");
        Oturum oturum = baglan(sahip);
        oturum.yukle(video);
        oturum.komut("{\"action\":\"PLAY\"}");

        oturum.gonder("{\"action\":\"" + islem + "\",\"videoId\":" + baska + ",\"positionSeconds\":3}");

        oturum.hata(409, "Komut artık yüklü olmayan bir video için");
        assertThat(durum(uye).playing()).isTrue();
        assertThat(durum(uye).videoId()).isEqualTo(video);
    }

    @Test
    void commandThatChangesNothing_publishesNothing_andIsNoActivity() {
        Oturum oturum = baglan(sahip);
        oturum.yukle(video);
        Instant once = sonEtkinlik();
        saat.advance(Duration.ofSeconds(1));

        oturum.gonder("{\"action\":\"PAUSE\"}");
        oturum.gonder("{\"action\":\"SEEK\",\"positionSeconds\":0}");
        oturum.gonder("{\"action\":\"LOAD\",\"videoId\":" + video + "}");
        oncekilerIslensin(oturum);
        assertThat(sonEtkinlik()).isEqualTo(once);
        assertThat(oturum.olaylar).isEmpty();

        String sonraki = oturum.komut("{\"action\":\"PLAY\"}");
        assertThat((Boolean) JsonPath.read(sonraki, "$.payload.playing")).isTrue();
        Instant oynatma = sonEtkinlik();
        assertThat(oynatma).isAfter(once);
        saat.advance(Duration.ofSeconds(1));
        oturum.gonder("{\"action\":\"PLAY\"}");
        oncekilerIslensin(oturum);
        assertThat(sonEtkinlik()).isEqualTo(oynatma);
        assertThat(oturum.olaylar).isEmpty();
    }

    @Test
    void playPauseAndSeek_areActivity_loadIsNot() {
        Oturum oturum = baglan(sahip);
        Instant once = sonEtkinlik();
        saat.advance(Duration.ofMinutes(1));
        oturum.yukle(video);
        assertThat(sonEtkinlik()).isEqualTo(once);

        for (String komut : new String[] {"{\"action\":\"PLAY\"}", "{\"action\":\"SEEK\",\"positionSeconds\":7}",
                "{\"action\":\"PAUSE\"}"}) {
            saat.advance(Duration.ofMinutes(1));
            oturum.komut(komut);
            assertThat(sonEtkinlik()).as(komut).isEqualTo(Instant.now(saat));
        }
    }

    @Test
    void measuredAt_growsWithEveryChange_evenWhenTheClockStandsStillOrStepsBack() {
        Oturum birinci = baglan(sahip);
        Instant ilk = olcum(birinci.yukle(video));
        Instant ikinci = olcum(birinci.komut("{\"action\":\"PLAY\"}"));
        saat.advance(Duration.ofSeconds(-30));
        String durdu = birinci.komut("{\"action\":\"PAUSE\"}");

        assertThat(ikinci).isAfter(ilk);
        assertThat(olcum(durdu)).isAfter(ikinci);
        assertThat(konum(durdu, "$.payload")).isZero();
    }

    @Test
    void parallelCommandsOfTwoModerators_areOrdered() throws Exception {
        Oturum izleyen = baglan(uye);
        Oturum birinci = baglan(sahip);
        birinci.yukle(video);
        Oturum ikinci = baglan(moderator);
        assertThat(izleyen.sonrakiOlay("PLAYBACK_CHANGED")).contains("\"playing\":false");
        int adet = 10;

        CompletableFuture<Void> digeri = CompletableFuture.runAsync(() -> atla(ikinci, 1000, adet));
        atla(birinci, 2000, adet);
        digeri.get(10, TimeUnit.SECONDS);

        Map<Instant, Double> olaylar = new TreeMap<>();
        for (int i = 0; i < 2 * adet; i++) {
            String olay = izleyen.sonrakiOlay("PLAYBACK_CHANGED");
            olaylar.put(olcum(olay), konum(olay, "$.payload"));
        }
        // Harita aynı ölçüm anlarını birleştirirdi.
        assertThat(olaylar).hasSize(2 * adet);
        Instant enYeni = ((TreeMap<Instant, Double>) olaylar).lastKey();
        PlaybackResponse okunan = durum(uye);
        assertThat(okunan.measuredAt()).isEqualTo(enYeni);
        assertThat(okunan.positionSeconds()).isEqualTo(olaylar.get(enYeni));
    }

    // --- Yetki ---

    @Test
    void member_cannotControl_andOnlyThatConnectionHearsWhy() {
        Oturum yonetici = baglan(sahip);
        yonetici.yukle(video);
        Oturum ayniUyeninDigeri = baglan(uye);
        Oturum uyeninki = baglan(uye);

        for (String komut : new String[] {"{\"action\":\"LOAD\",\"videoId\":" + video + "}", "{\"action\":\"PLAY\"}",
                "{\"action\":\"PAUSE\"}", "{\"action\":\"SEEK\",\"positionSeconds\":5}"}) {
            uyeninki.gonder(komut);
            uyeninki.hata(403, YETKI_YOK);
        }

        assertThat((Boolean) JsonPath.read(yonetici.komut("{\"action\":\"PLAY\"}"), "$.payload.playing")).isTrue();
        assertThat(yonetici.hatalar).isEmpty();
        assertThat(ayniUyeninDigeri.hatalar).isEmpty();
        assertThat(uyeninki.baglanti.isOpen()).isTrue();
    }

    @Test
    void nonMemberAndPlatformAdmin_areRefused_likeOverRest() {
        for (TestUser yabanci : new TestUser[] {users.create(), users.admin()}) {
            Connection baglanti = istemci.connect(yabanci.bearer());
            BlockingQueue<String> hatalar = baglanti.subscribe(HATALAR);
            RealtimeClient.letTheServerFinishWriting();

            gonder(baglanti, oda, "{\"action\":\"LOAD\",\"videoId\":" + video + "}");

            hata(hatalar, 403, UYE_DEGIL);
            assertThat(baglanti.isOpen()).isTrue();
            assertThat(send(GET, yabanci, yol(oda), null)).hasStatus(403);
        }
        assertThat(satirSayisi()).isZero();
    }

    @Test
    void missingRoom_isRefused() {
        Oturum oturum = baglan(sahip);

        gonder(oturum.baglanti, 999_999_999L, "{\"action\":\"PLAY\"}");

        oturum.hata(404, "Oda bulunamadı: id=999999999");
    }

    /** Üyelik olay yayınlanmadan silinir: soket açık kalır, komutu kilit altındaki yetki denetimi reddeder. */
    @Test
    void removedModerator_withAnOpenSocket_cannotControl() {
        Oturum oturum = baglan(moderator);
        veritabani.update("DELETE FROM room_memberships WHERE room_id = ? AND user_id = ?", oda, moderator.id());

        oturum.gonder("{\"action\":\"LOAD\",\"videoId\":" + video + "}");

        oturum.hata(403, UYE_DEGIL);
        assertThat(satirSayisi()).isZero();
    }

    @Test
    void kickedModerator_andDisabledAccount_loseTheConnection_andCannotReturn() {
        Oturum cikarilan = baglan(moderator);
        Oturum kapatilan = baglan(sahip);

        assertThat(send(DELETE, sahip, "/api/rooms/" + oda + "/members/" + moderator.id(), null)).hasStatus(204);
        cikarilan.baglanti.awaitClosed();
        assertThat(send(PATCH, users.admin(), "/api/users/" + sahip.id(), "{\"enabled\":false}")).hasStatusOk();
        kapatilan.baglanti.awaitClosed();

        Connection yeniden = istemci.connect(moderator.bearer());
        BlockingQueue<String> hatalar = yeniden.subscribe(HATALAR);
        RealtimeClient.letTheServerFinishWriting();
        gonder(yeniden, oda, "{\"action\":\"LOAD\",\"videoId\":" + video + "}");
        hata(hatalar, 403, UYE_DEGIL);
        assertThat(istemci.open(sahip.bearer()).awaitError()).isEqualTo("Token geçersiz veya süresi dolmuş");
        assertThat(satirSayisi()).isZero();
    }

    /** Yetki, oda kilidi alındıktan sonra sorulur: komut beklerken rolü düşen kişi geçemez. */
    @Test
    void permission_isCheckedUnderTheRoomLock() throws Exception {
        PlaybackService servis = baglam.getBean(PlaybackService.class);
        var islem = new TransactionTemplate(baglam.getBean(PlatformTransactionManager.class));

        CompletableFuture<Void> bekleyen = RoomLock.whileRequestWaits(odaDeposu, islem, oda,
                () -> {
                    servis.execute(oda, new PlaybackCommand(PlaybackCommand.Action.LOAD, video, null),
                            moderator.id());
                    return null;
                },
                () -> veritabani.update("UPDATE room_memberships SET role = 'MEMBER' WHERE room_id = ? "
                        + "AND user_id = ?", oda, moderator.id()));

        assertThatThrownBy(() -> bekleyen.get(30, TimeUnit.SECONDS))
                .hasCauseInstanceOf(ForbiddenOperationException.class);
        assertThat(satirSayisi()).isZero();
    }

    /** Kilidi beklerken hesabı kapatılan kişinin komutu uygulanmaz. */
    @Test
    void disabledAccount_cannotControl_evenWhenItWasAlreadyWaiting() {
        PlaybackService servis = baglam.getBean(PlaybackService.class);
        var islem = new TransactionTemplate(baglam.getBean(PlatformTransactionManager.class));

        CompletableFuture<Void> bekleyen = RoomLock.whileRequestWaits(odaDeposu, islem, oda,
                () -> {
                    servis.execute(oda, new PlaybackCommand(PlaybackCommand.Action.LOAD, video, null),
                            moderator.id());
                    return null;
                },
                () -> veritabani.update("UPDATE users SET enabled = 0 WHERE id = ?", moderator.id()));

        assertThatThrownBy(() -> bekleyen.get(30, TimeUnit.SECONDS))
                .hasCauseInstanceOf(ForbiddenOperationException.class)
                .hasMessageContaining("Hesap devre dışı");
        assertThat(satirSayisi()).isZero();
    }

    // --- Geçersiz komut ---

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
            {"action":"SEEK","positionSeconds":-0.5}    | positionSeconds 0 ile 86400 arasında olmalı
            {"action":"SEEK","positionSeconds":"NaN"}   | positionSeconds 0 ile 86400 arasında olmalı
            {"action":"PLAY","positionSeconds":86400.5} | positionSeconds 0 ile 86400 arasında olmalı
            {"action":"PLAY","positionSeconds":1e400}   | positionSeconds 0 ile 86400 arasında olmalı
            {"action":"SEEK"}                           | positionSeconds boş olamaz
            {"action":"LOAD"}                           | videoId boş olamaz
            {"positionSeconds":1}                       | action boş olamaz
            {"action":"STOP"}                           | İstek gövdesi okunamadı
            {"action":"play"}                           | İstek gövdesi okunamadı
            {"action":1}                                | İstek gövdesi okunamadı
            {"action":"SEEK","positionSeconds":"5"}     | İstek gövdesi okunamadı
            {"action":"SEEK","videoId":1.5}             | İstek gövdesi okunamadı
            {"action":"SEEK",                           | İstek gövdesi okunamadı
            null                                        | İstek gövdesi okunamadı
            ''                                          | İstek gövdesi okunamadı
            """)
    void invalidCommand_isRefused_andChangesNothing(String komut, String mesaj) {
        Oturum oturum = baglan(sahip);
        oturum.yukle(video);

        oturum.gonder(komut);

        oturum.hata(400, mesaj);
        assertThat((Boolean) JsonPath.read(oturum.komut("{\"action\":\"PLAY\"}"), "$.payload.playing")).isTrue();
    }

    @ParameterizedTest
    @ValueSource(doubles = {0, 86_400})
    void positionLimits_areAccepted(double sinir) {
        Oturum oturum = baglan(sahip);
        oturum.yukle(video);
        saat.advance(Duration.ofSeconds(1));
        oturum.komut("{\"action\":\"PLAY\",\"positionSeconds\":5}");
        saat.advance(Duration.ofSeconds(1));

        String atladi = oturum.komut("{\"action\":\"SEEK\",\"positionSeconds\":" + sinir + "}");

        assertThat(konum(atladi, "$.payload")).isEqualTo(sinir);
        saat.advance(Duration.ofSeconds(10));
        assertThat(konum(oturum.komut("{\"action\":\"PAUSE\"}"), "$.payload")).isEqualTo(Math.min(sinir + 10, 86_400));
    }

    @Test
    void seekToTheLimit_isAChange_whenThePlayingVideoHasRunPastIt() {
        Oturum oturum = baglan(sahip);
        oturum.yukle(video);
        saat.advance(Duration.ofSeconds(1));
        oturum.komut("{\"action\":\"PLAY\",\"positionSeconds\":86400}");
        saat.advance(Duration.ofSeconds(100));

        oturum.gonder("{\"action\":\"SEEK\",\"positionSeconds\":86400}");
        oncekilerIslensin(oturum);

        String atladi = oturum.olaylar.poll();
        assertThat(atladi).as("SEEK olayı").isNotNull();
        assertThat(konum(atladi, "$.payload")).isEqualTo(86_400);
        assertThat(durum(uye).measuredAt()).isEqualTo(olcum(atladi));
    }

    /** REST gibi: bilinmeyen alan yok sayılır. */
    @Test
    void unknownField_isIgnored_asOverRest() {
        Oturum oturum = baglan(sahip);

        String olay = oturum.komut("{\"action\":\"LOAD\",\"videoId\":" + video + ",\"fazla\":true}");

        assertThat((Integer) JsonPath.read(olay, "$.payload.videoId")).isEqualTo(video.intValue());
    }

    @Test
    void load_refusesVideoOfAnotherRoom() {
        Long digerOda = rooms.create(sahip, RoomType.WATCH, RoomVisibility.PRIVATE, 10);
        Long yabanciVideo = videoEkle(digerOda, sahip, "yabanciVid1");
        Oturum oturum = baglan(sahip);

        oturum.gonder("{\"action\":\"LOAD\",\"videoId\":" + yabanciVideo + "}");

        oturum.hata(404, "Video bulunamadı: id=" + yabanciVideo);
        assertThat(satirSayisi()).isZero();
    }

    @Test
    void roomsThatAreNotForWatching_areRefused_overBothDoors() {
        Long calisma = rooms.create(sahip, RoomType.STUDY, RoomVisibility.PRIVATE, 10);
        String mesaj = "Ortak oynatma yalnız izleme odasında yapılabilir";
        Oturum oturum = baglan(sahip);

        var cevap = send(GET, sahip, yol(calisma), null);
        gonder(oturum.baglanti, calisma, "{\"action\":\"PLAY\"}");

        assertThat(cevap).hasStatus(400);
        assertThat((String) read(cevap, "$.message")).isEqualTo(mesaj);
        oturum.hata(400, mesaj);
    }

    @ParameterizedTest
    @ValueSource(strings = {"/app/rooms/{id}/playback/", "/app/rooms/0{id}/playback", "/app/rooms/*/playback",
            "/app/rooms/{id}/playback/x", "/topic/rooms/{id}/playback", "/rooms/{id}/playback"})
    void send_toAnythingElse_isStillRefused(String hedef) {
        Connection baglanti = istemci.connect(sahip.bearer());

        baglanti.awaitConnected().send(hedef.replace("{id}", String.valueOf(oda)),
                ("{\"action\":\"LOAD\",\"videoId\":" + video + "}").getBytes(StandardCharsets.UTF_8));

        assertThat(baglanti.awaitError()).isEqualTo("Bu işleme izin verilmiyor");
        baglanti.awaitClosed();
        assertThat(satirSayisi()).isZero();
    }

    @Test
    void commandDestination_cannotBeSubscribed() {
        Connection baglanti = istemci.connect(sahip.bearer());

        baglanti.subscribe("/app/rooms/" + oda + "/playback");

        assertThat(baglanti.awaitError()).isEqualTo("Bu işleme izin verilmiyor");
    }

    // --- Kuyruk ---

    @Test
    void deletingThePlayingVideo_emptiesTheState_andTellsEveryone() {
        Oturum oturum = baglan(sahip);
        oturum.yukle(video);
        Instant onceki = olcum(oturum.komut("{\"action\":\"PLAY\",\"positionSeconds\":20}"));

        assertThat(send(DELETE, sahip, videoYolu(oda, video), null)).hasStatus(204);

        String bosaldi = oturum.sonrakiOlay("PLAYBACK_CHANGED");
        assertThat((Object) JsonPath.read(bosaldi, "$.payload.videoId")).isNull();
        assertThat((Object) JsonPath.read(bosaldi, "$.payload.youtubeVideoId")).isNull();
        assertThat((Boolean) JsonPath.read(bosaldi, "$.payload.playing")).isFalse();
        assertThat(konum(bosaldi, "$.payload")).isZero();
        assertThat(olcum(bosaldi)).isAfter(onceki);
        assertThat(durum(uye).videoId()).isNull();
        oturum.gonder("{\"action\":\"PLAY\"}");
        oturum.hata(409, "Yüklü video yok");
    }

    @ParameterizedTest
    @ValueSource(strings = {"PUT", "PATCH"})
    void changingTheYoutubeIdOfThePlayingVideo_emptiesTheState(String metot) {
        Long uyeninki = videoEkle(oda, uye, "uyeninVid01");
        Oturum oturum = baglan(sahip);
        oturum.yukle(uyeninki);
        oturum.komut("{\"action\":\"PLAY\"}");
        String govde = "PUT".equals(metot)
                ? "{\"youtubeVideoId\":\"baskaBirSey\",\"title\":\"Video\",\"position\":2}"
                : "{\"youtubeVideoId\":\"baskaBirSey\"}";

        assertThat(send("PUT".equals(metot) ? PUT : PATCH, uye, videoYolu(oda, uyeninki), govde)).hasStatusOk();

        assertThat((Object) JsonPath.read(oturum.sonrakiOlay("PLAYBACK_CHANGED"), "$.payload.videoId")).isNull();
        assertThat(durum(uye).videoId()).isNull();
        assertThat(durum(uye).playing()).isFalse();
    }

    @Test
    void otherQueueChanges_leaveThePlaybackAlone() {
        Long diger = videoEkle(oda, sahip, "ikinciVid02");
        Oturum oturum = baglan(sahip);
        oturum.yukle(video);
        oturum.komut("{\"action\":\"PLAY\"}");

        assertThat(send(PATCH, sahip, videoYolu(oda, video), "{\"title\":\"Yeni\",\"position\":2}")).hasStatusOk();
        assertThat(send(PATCH, sahip, videoYolu(oda, video), "{\"youtubeVideoId\":\"ilkVideo001\"}")).hasStatusOk();
        assertThat(send(PATCH, sahip, videoYolu(oda, diger), "{\"youtubeVideoId\":\"baskaBirSey\"}")).hasStatusOk();
        assertThat(send(DELETE, sahip, videoYolu(oda, diger), null)).hasStatus(204);
        String durdu = oturum.sonrakiOlay("PLAYBACK_CHANGED", "{\"action\":\"PAUSE\"}");

        assertThat((Integer) JsonPath.read(durdu, "$.payload.videoId")).isEqualTo(video.intValue());
        assertThat((Boolean) JsonPath.read(durdu, "$.payload.playing")).isFalse();
    }

    // --- Sonradan gelen ve yeniden açılış ---

    @Test
    void lateSubscriber_getsThePositionFromTheState() {
        Oturum oturum = baglan(moderator);
        oturum.yukle(video);
        saat.advance(Duration.ofSeconds(1));
        oturum.komut("{\"action\":\"PLAY\",\"positionSeconds\":40}");
        saat.advance(Duration.ofSeconds(8));

        String durum = istemci.connect(uye.bearer()).awaitState(oda);

        assertThat((Integer) JsonPath.read(durum, "$.playback.videoId")).isEqualTo(video.intValue());
        assertThat((Boolean) JsonPath.read(durum, "$.playback.playing")).isTrue();
        Instant olculdu = Instant.parse(JsonPath.read(durum, "$.playback.measuredAt"));
        Instant sunucu = Instant.parse(JsonPath.read(durum, "$.playback.serverTime"));
        assertThat(konum(durum, "$.playback") + Duration.between(olculdu, sunucu).toSeconds()).isEqualTo(48);
    }

    @Test
    void stateSubscription_hasNoPlaybackOutsideWatchRooms_andAnEmptyOneBeforeTheFirstLoad() {
        Long calisma = rooms.create(sahip, RoomType.STUDY, RoomVisibility.PRIVATE, 10);
        Connection baglanti = istemci.connect(sahip.bearer());

        assertThat((Object) JsonPath.read(baglanti.awaitState(calisma), "$.playback")).isNull();
        String izleme = baglanti.awaitState(oda);
        assertThat((Object) JsonPath.read(izleme, "$.playback.videoId")).isNull();
        assertThat((Boolean) JsonPath.read(izleme, "$.playback.playing")).isFalse();
    }

    @Test
    void stateSubscription_reportsErrorsInTheSameShape() {
        doThrow(new ResourceNotFoundException("Oda", oda)).when(durumServisi).state(oda, uye.id());
        Connection baglanti = istemci.connect(uye.bearer());
        BlockingQueue<String> hatalar = baglanti.subscribe(HATALAR);
        RealtimeClient.letTheServerFinishWriting();

        baglanti.subscribe("/app/rooms/" + oda + "/state");

        hata(hatalar, 404, "Oda bulunamadı: id=" + oda);
        assertThat(baglanti.isOpen()).isTrue();
    }

    @Test
    void constraintViolation_isAnsweredLikeOverRest() {
        var neden = new ConstraintViolationException("kısıt", new SQLException("x", "23000", 1062), "uk");
        doThrow(new DataIntegrityViolationException("x", neden)).when(durumServisi).state(oda, uye.id());
        Connection baglanti = istemci.connect(uye.bearer());
        BlockingQueue<String> hatalar = baglanti.subscribe(HATALAR);
        RealtimeClient.letTheServerFinishWriting();

        baglanti.subscribe("/app/rooms/" + oda + "/state");

        hata(hatalar, 409, "Kayıt mevcut verilerle çakışıyor");
    }

    /** GVN-03: aynı veritabanıyla yeni açılan uygulama durumu okur. */
    @Test
    void state_survivesARestart() {
        Oturum oturum = baglan(sahip);
        oturum.yukle(video);
        oturum.komut("{\"action\":\"PLAY\",\"positionSeconds\":30}");
        PlaybackResponse once = durum(sahip);
        var ortam = baglam.getEnvironment();

        try (ConfigurableApplicationContext yeni = new SpringApplicationBuilder(RoomMatesApplication.class)
                .profiles("test")
                .run("--server.port=0",
                        "--spring.datasource.url=" + ortam.getProperty("spring.datasource.url"),
                        "--spring.datasource.username=" + ortam.getProperty("spring.datasource.username"),
                        "--spring.datasource.password=" + ortam.getProperty("spring.datasource.password"))) {
            PlaybackResponse sonra = yeni.getBean(PlaybackService.class).state(oda, sahip.id());

            assertThat(sonra.videoId()).isEqualTo(video);
            assertThat(sonra.playing()).isTrue();
            assertThat(sonra.positionSeconds()).isEqualTo(30);
            assertThat(sonra.measuredAt()).isEqualTo(once.measuredAt());
        }
    }

    @Test
    void roomDeletion_removesTheState() {
        Oturum oturum = baglan(sahip);
        oturum.yukle(video);

        assertThat(send(DELETE, sahip, "/api/rooms/" + oda, null)).hasStatus(204);

        assertThat(satirSayisi()).isZero();
    }

    // --- Yardımcılar ---

    private void atla(Oturum oturum, int ilk, int adet) {
        for (int i = 0; i < adet; i++) {
            oturum.gonder("{\"action\":\"SEEK\",\"positionSeconds\":" + (ilk + i) + "}");
        }
    }

    /**
     * Bir bağlantının kareleri sırayla işlenir ve olay commit ile kuyruğa girer: bu hata geldiğinde önceki komutlar
     * bitmiştir.
     */
    private void oncekilerIslensin(Oturum oturum) {
        oturum.gonder("{}");
        oturum.hata(400, "action boş olamaz");
    }

    /** Odaya abone, hata kuyruğunu dinleyen bağlantı. */
    private Oturum baglan(TestUser kisi) {
        Connection baglanti = istemci.connect(kisi.bearer());
        BlockingQueue<String> hatalar = baglanti.subscribe(HATALAR);
        return new Oturum(baglanti, baglanti.join(oda), hatalar);
    }

    private final class Oturum {
        private final Connection baglanti;
        private final BlockingQueue<String> olaylar;
        private final BlockingQueue<String> hatalar;

        private Oturum(Connection baglanti, BlockingQueue<String> olaylar, BlockingQueue<String> hatalar) {
            this.baglanti = baglanti;
            this.olaylar = olaylar;
            this.hatalar = hatalar;
        }

        void gonder(String komut) {
            PlaybackIT.this.gonder(baglanti, oda, komut);
        }

        /** Komutu gönderir ve yayınlanan olayı döner. */
        String komut(String komut) {
            return sonrakiOlay("PLAYBACK_CHANGED", komut);
        }

        String yukle(Long videoId) {
            return komut("{\"action\":\"LOAD\",\"videoId\":" + videoId + "}");
        }

        String sonrakiOlay(String tur, String komut) {
            gonder(komut);
            return sonrakiOlay(tur);
        }

        /** Kuyruk olaylarını atlayarak sıradaki oynatma olayı. */
        String sonrakiOlay(String tur) {
            String olay = poll(olaylar);
            while (olay != null && olay.contains("\"QUEUE_CHANGED\"")) {
                olay = poll(olaylar);
            }
            assertThat(olay).as("olay, hatalar: %s", hatalar).contains("\"type\":\"" + tur + "\"");
            return olay;
        }

        void hata(int durum, String mesaj) {
            PlaybackIT.hata(hatalar, durum, mesaj);
        }
    }

    private void gonder(Connection baglanti, Long roomId, String komut) {
        baglanti.awaitConnected().send("/app/rooms/" + roomId + "/playback", komut.getBytes(StandardCharsets.UTF_8));
    }

    private static void hata(BlockingQueue<String> hatalar, int durum, String mesaj) {
        assertThat(poll(hatalar)).isEqualTo("{\"status\":" + durum + ",\"message\":\"" + mesaj + "\"}");
    }

    private PlaybackResponse durum(TestUser kisi) {
        var cevap = send(GET, kisi, yol(oda), null);
        assertThat(cevap).hasStatusOk();
        Number videoId = read(cevap, "$.videoId");
        String olculdu = read(cevap, "$.measuredAt");
        return new PlaybackResponse(videoId == null ? null : videoId.longValue(), read(cevap, "$.youtubeVideoId"),
                read(cevap, "$.playing"), ((Number) read(cevap, "$.positionSeconds")).doubleValue(),
                olculdu == null ? null : Instant.parse(olculdu), Instant.parse(read(cevap, "$.serverTime")));
    }

    private static double konum(String json, String kok) {
        return ((Number) JsonPath.read(json, kok + ".positionSeconds")).doubleValue();
    }

    private static Instant olcum(String olay) {
        return Instant.parse(JsonPath.read(olay, "$.payload.measuredAt"));
    }

    private static String yol(Long roomId) {
        return "/api/rooms/" + roomId + "/playback";
    }

    private static String videoYolu(Long roomId, Long videoId) {
        return "/api/rooms/" + roomId + "/videos/" + videoId;
    }

    private Long videoEkle(Long roomId, TestUser ekleyen, String youtubeVideoId) {
        var cevap = send(POST, ekleyen, "/api/rooms/" + roomId + "/videos",
                "{\"youtubeVideoId\":\"" + youtubeVideoId + "\",\"title\":\"Video\"}");
        assertThat(cevap).hasStatus(201);
        return ((Number) read(cevap, "$.id")).longValue();
    }

    private int satirSayisi() {
        return veritabani.queryForObject("SELECT COUNT(*) FROM playback_states WHERE room_id = ?", Integer.class, oda);
    }

    private Instant sonEtkinlik() {
        return Instant.parse(read(send(GET, sahip, "/api/rooms/" + oda, null), "$.lastActivityAt"));
    }

    /**
     * Testin ilerlettiği saat. Yarım saat geriden başlar: şema ortaktır ve liste testleri en yeni kaydın kendilerininki
     * olmasını bekler; token süresi ise gerçek saatle denetlendiği için daha geriye gidilmez.
     */
    static class TestClock extends Clock {
        private volatile Instant an = Instant.now().minus(30, ChronoUnit.MINUTES).truncatedTo(ChronoUnit.SECONDS);

        void advance(Duration sure) {
            an = an.plus(sure);
        }

        @Override
        public Instant instant() {
            return an;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId dilim) {
            throw new UnsupportedOperationException();
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class ClockConfig {
        @Bean
        @Primary
        TestClock testClock() {
            return new TestClock();
        }
    }
}
