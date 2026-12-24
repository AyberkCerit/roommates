package com.roommates.video;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.http.HttpMethod.DELETE;
import static org.springframework.http.HttpMethod.GET;
import static org.springframework.http.HttpMethod.PATCH;
import static org.springframework.http.HttpMethod.POST;
import static org.springframework.http.HttpMethod.PUT;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import javax.sql.DataSource;

import jakarta.persistence.EntityManagerFactory;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.ApplicationContext;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.roommates.room.RoomDeletionService;
import com.roommates.room.RoomRepository;
import com.roommates.room.RoomRole;
import com.roommates.room.RoomType;
import com.roommates.room.RoomVisibility;
import com.roommates.support.AbstractIT;
import com.roommates.support.QueryCount;
import com.roommates.support.RoomLock;
import com.roommates.support.TestUsers.TestUser;

@MockitoSpyBean(types = {RoomRepository.class, VideoQueueItemRepository.class})
class VideoPermissionIT extends AbstractIT {
    private static final long OLMAYAN = 999_999_999L;
    private static final Instant ESKI = Instant.parse("2026-12-01T10:00:00Z");
    private static final String KIMLIK = "dQw4w9WgXcQ";

    private ApplicationContext baglam;
    private RoomRepository odaDeposu;
    private VideoQueueItemRepository videoDeposu;
    private JdbcTemplate veritabani;
    private TransactionTemplate islem;

    private TestUser sahip;
    private TestUser moderator;
    private TestUser uye;
    private TestUser ikinciUye;
    private TestUser disaridan;
    private Long oda;

    @BeforeEach
    void hazirla(ApplicationContext baglam) {
        this.baglam = baglam;
        odaDeposu = baglam.getBean(RoomRepository.class);
        videoDeposu = baglam.getBean(VideoQueueItemRepository.class);
        veritabani = new JdbcTemplate(baglam.getBean(DataSource.class));
        islem = new TransactionTemplate(baglam.getBean(PlatformTransactionManager.class));
        sahip = users.create();
        moderator = users.create();
        uye = users.create();
        ikinciUye = users.create();
        disaridan = users.create();
        oda = oda(RoomType.WATCH, RoomVisibility.PUBLIC);
    }

    @ParameterizedTest
    @ValueSource(strings = {"PUBLIC", "PRIVATE"})
    void nonMember_isForbiddenEverywhere(RoomVisibility gorunurluk) {
        Long hedefOda = oda(RoomType.WATCH, gorunurluk);
        Long video = ekle(uye, hedefOda, "Üyenin videosu");

        for (TestUser yabanci : List.of(disaridan, users.admin())) {
            assertThat(send(GET, yabanci, yol(hedefOda), null)).hasStatus(HttpStatus.FORBIDDEN);
            assertThat(send(GET, yabanci, yol(hedefOda, video), null)).hasStatus(HttpStatus.FORBIDDEN);
            assertThat(send(POST, yabanci, yol(hedefOda), govde("Yeni", null))).hasStatus(HttpStatus.FORBIDDEN);
            assertThat(send(PUT, yabanci, yol(hedefOda, video), govde("Yeni", 1))).hasStatus(HttpStatus.FORBIDDEN);
            assertThat(send(PATCH, yabanci, yol(hedefOda, video), govde("Yeni", null)))
                    .hasStatus(HttpStatus.FORBIDDEN);
            assertThat(send(DELETE, yabanci, yol(hedefOda, video), null)).hasStatus(HttpStatus.FORBIDDEN);
            // Üye olmayan, videonun var olup olmadığını da öğrenemez.
            assertThat(send(GET, yabanci, yol(hedefOda, OLMAYAN), null)).hasStatus(HttpStatus.FORBIDDEN);
        }
        assertThat(basliklar(hedefOda)).containsExactly("Üyenin videosu");
    }

    @Test
    void missingRoomOrVideo_isNotFound() {
        Long digerOda = oda(RoomType.WATCH, RoomVisibility.PUBLIC);
        Long digerOdaninVideosu = ekle(uye, digerOda, "Başka odada");

        for (TestUser kisi : List.of(sahip, disaridan, users.admin())) {
            assertThat(send(GET, kisi, yol(OLMAYAN), null)).hasStatus(HttpStatus.NOT_FOUND);
            assertThat(send(POST, kisi, yol(OLMAYAN), govde("Yeni", 99))).hasStatus(HttpStatus.NOT_FOUND);
            hepsiBulunamaz(kisi, yol(OLMAYAN, digerOdaninVideosu));
        }
        hepsiBulunamaz(sahip, yol(oda, OLMAYAN));
        hepsiBulunamaz(sahip, yol(oda, digerOdaninVideosu));
        assertThat(basliklar(digerOda)).containsExactly("Başka odada");
    }

    @Test
    void member_addsAndDeletesOnlyOwnVideo() {
        Long birinci = ekle(uye, oda, "1");
        Long ikinci = ekle(ikinciUye, oda, "2");
        ekle(uye, oda, "3");
        ekle(sahip, oda, "4");

        assertThat(send(DELETE, uye, yol(oda, ikinci), null)).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(basliklar(oda)).containsExactly("1", "2", "3", "4");

        assertThat(send(DELETE, uye, yol(oda, birinci), null)).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(send(DELETE, moderator, yol(oda, ikinci), null)).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(basliklar(oda)).containsExactly("3", "4");
        assertThat(siralar(oda)).containsExactly(1, 2);
    }

    @Test
    void formerMember_cannotTouchTheVideoLeftBehind() {
        Long video = ekle(uye, oda, "Eski üyenin");
        rooms.removeMember(oda, uye);

        assertThat(send(PATCH, uye, yol(oda, video), govde("Yeni", null))).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(send(DELETE, uye, yol(oda, video), null)).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(basliklar(oda)).containsExactly("Eski üyenin");
    }

    @ParameterizedTest
    @ValueSource(strings = {"PUT", "PATCH"})
    void content_isChangedByAdderOrModerator(HttpMethod metot) {
        Long video = ekle(uye, oda, "İlk");

        assertThat(send(metot, ikinciUye, yol(oda, video), govde("Ele geçirildi", 1)))
                .hasStatus(HttpStatus.FORBIDDEN);
        assertThat(basliklar(oda)).containsExactly("İlk");

        for (TestUser yetkili : List.of(uye, moderator, sahip)) {
            String baslik = "Değiştiren " + yetkili.username();
            MvcTestResult sonuc = send(metot, yetkili, yol(oda, video),
                    "{\"youtubeVideoId\": \"aaaaaaaaaaa\", \"title\": \"" + baslik + "\", \"position\": 1}");
            assertThat(sonuc).hasStatus(HttpStatus.OK);
            assertThat((String) read(sonuc, "$.title")).isEqualTo(baslik);
            assertThat((String) read(sonuc, "$.youtubeVideoId")).isEqualTo("aaaaaaaaaaa");
            assertThat((String) read(sonuc, "$.addedByUsername")).isEqualTo(uye.username());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"PUT", "PATCH"})
    void order_isChangedOnlyByModerator(HttpMethod metot) {
        ekle(sahip, oda, "1");
        Long uyeninki = ekle(uye, oda, "2");
        ekle(sahip, oda, "3");

        // Yetki, sıranın geçerliliğinden önce denetlenir.
        for (int sira : new int[] {1, 3, 99}) {
            assertThat(send(metot, uye, yol(oda, uyeninki), govde("2", sira))).hasStatus(HttpStatus.FORBIDDEN);
        }
        assertThat(send(metot, uye, yol(oda, uyeninki), govde("2", 2))).hasStatus(HttpStatus.OK);
        assertThat(basliklar(oda)).containsExactly("1", "2", "3");

        assertThat(send(metot, moderator, yol(oda, uyeninki), govde("2", 4))).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(send(metot, moderator, yol(oda, uyeninki), govde("2", 1))).hasStatus(HttpStatus.OK);
        assertThat(basliklar(oda)).containsExactly("2", "1", "3");
        assertThat(send(metot, sahip, yol(oda, uyeninki), govde("2", 3))).hasStatus(HttpStatus.OK);
        assertThat(basliklar(oda)).containsExactly("1", "3", "2");
        assertThat(siralar(oda)).containsExactly(1, 2, 3);
    }

    @Test
    void patch_idInBody_isCheckedAfterPermission() {
        Long video = ekle(uye, oda, "Video");

        assertThat(send(PATCH, ikinciUye, yol(oda, video), "{\"id\": 1}")).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(send(PATCH, uye, yol(oda, video), "{\"id\": 1}")).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void add_memberOnlyAppends() {
        ekle(uye, oda, "1");
        MvcTestResult sondaki = send(POST, uye, yol(oda), govde("2", 2));
        assertThat(sondaki).hasStatus(HttpStatus.CREATED);
        assertThat((Integer) read(sondaki, "$.position")).isEqualTo(2);

        for (int sira : new int[] {1, 2, 4}) {
            assertThat(send(POST, uye, yol(oda), govde("Araya", sira))).hasStatus(HttpStatus.FORBIDDEN);
        }

        assertThat(send(POST, moderator, yol(oda), govde("Uzağa", 4))).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(send(POST, moderator, yol(oda), govde("Araya", 2))).hasStatus(HttpStatus.CREATED);
        assertThat(basliklar(oda)).containsExactly("1", "Araya", "2");
        assertThat(siralar(oda)).containsExactly(1, 2, 3);
    }

    @Test
    void add_onlyToWatchRoom() {
        Long calismaOdasi = oda(RoomType.STUDY, RoomVisibility.PUBLIC);

        assertThat(send(POST, uye, yol(calismaOdasi), govde("Yeni", null))).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(send(POST, disaridan, yol(calismaOdasi), govde("Yeni", null))).hasStatus(HttpStatus.FORBIDDEN);
    }

    @Test
    void add_201stVideoIsRejected() {
        for (int sira = 1; sira <= 199; sira++) {
            videoYaz(oda, uye, sira);
        }
        Long ikiYuzuncu = ekle(uye, oda, "200");

        assertThat(send(POST, uye, yol(oda), govde("201", null))).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(send(POST, uye, yol(oda), govde("201", 201))).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(send(POST, moderator, yol(oda), govde("201", 1))).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(siralar(oda)).hasSize(200);

        assertThat(send(DELETE, uye, yol(oda, ikiYuzuncu), null)).hasStatus(HttpStatus.NO_CONTENT);
        ekle(uye, oda, "Yeni 200");
    }

    /**
     * Videoları sayan her istek diğerlerinin de saymasını kısa süre bekler: kilit varsa diğerleri sayamaz ve
     * süre dolar; kilit yoksa hepsi aynı sayıyı görür ve aynı sırayı alır.
     */
    @Test
    void video_concurrentAdds_keepGaplessOrder() throws Exception {
        CountDownLatch sayanlar = new CountDownLatch(5);
        doAnswer(cagri -> {
            Object sayi = cagri.callRealMethod();
            sayanlar.countDown();
            sayanlar.await(300, TimeUnit.MILLISECONDS);
            return sayi;
        }).when(videoDeposu).countByRoomId(anyLong());

        List<CompletableFuture<Integer>> istekler = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            String baslik = "Video " + i;
            istekler.add(CompletableFuture.supplyAsync(
                    () -> send(POST, uye, yol(oda), govde(baslik, null)).getResponse().getStatus()));
        }

        for (CompletableFuture<Integer> istek : istekler) {
            assertThat(istek.get(30, TimeUnit.SECONDS)).isEqualTo(201);
        }
        assertThat(siralar(oda)).containsExactly(1, 2, 3, 4, 5);
    }

    /** Önce video satırlarını, sonra odayı kilitleyen ekleme burada oda silmeyle deadlock'a girerdi. */
    @Test
    void add_waitsForRoomDeletionWithoutDeadlock() throws Exception {
        ekle(uye, oda, "1");
        ekle(uye, oda, "2");

        CompletableFuture<MvcTestResult> bekleyen = RoomLock.whileRequestWaits(odaDeposu, islem, oda,
                () -> send(POST, moderator, yol(oda), govde("Araya", 1)),
                () -> baglam.getBean(RoomDeletionService.class).delete(oda));

        assertThat(bekleyen.get(30, TimeUnit.SECONDS)).hasStatus(HttpStatus.NOT_FOUND);
    }

    /** Rol ve sıra kilitten sonra okunur. */
    @ParameterizedTest
    @ValueSource(strings = {"PUT", "PATCH", "DELETE"})
    void write_seesDemotionMadeWhileItWaitedForTheLock(HttpMethod metot) throws Exception {
        Long ilk = ekle(sahip, oda, "1");
        ekle(sahip, oda, "2");

        CompletableFuture<MvcTestResult> bekleyen = RoomLock.whileRequestWaits(odaDeposu, islem, oda,
                () -> send(metot, moderator, yol(oda, ilk), govde("Yeni", 2)),
                () -> rooms.changeRole(oda, moderator, RoomRole.MEMBER));

        assertThat(bekleyen.get(30, TimeUnit.SECONDS)).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(basliklar(oda)).containsExactly("1", "2");
    }

    @Test
    void onlyAddingAndReordering_areActivity() {
        assertThat(send(POST, moderator, yol(oda), govde("Geçersiz sıra", 5))).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(rooms.lastActivity(oda)).isEqualTo(ESKI);

        Long video = ekle(uye, oda, "1");
        assertThat(rooms.lastActivity(oda)).isAfter(ESKI);
        ekle(uye, oda, "2");

        rooms.setLastActivity(oda, ESKI);
        assertThat(send(PUT, uye, yol(oda, video), govde("Yeni başlık", 1))).hasStatus(HttpStatus.OK);
        assertThat(send(PATCH, uye, yol(oda, video), govde("Yine yeni", 1))).hasStatus(HttpStatus.OK);
        assertThat(rooms.lastActivity(oda)).isEqualTo(ESKI);

        assertThat(send(PATCH, moderator, yol(oda, video), "{\"position\": 2}")).hasStatus(HttpStatus.OK);
        assertThat(rooms.lastActivity(oda)).isAfter(ESKI);

        rooms.setLastActivity(oda, ESKI);
        assertThat(send(PUT, moderator, yol(oda, video), govde("Başa", 1))).hasStatus(HttpStatus.OK);
        assertThat(rooms.lastActivity(oda)).isAfter(ESKI);

        rooms.setLastActivity(oda, ESKI);
        assertThat(send(DELETE, uye, yol(oda, video), null)).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(rooms.lastActivity(oda)).isEqualTo(ESKI);
    }

    @Test
    void list_hasNoNPlusOne() {
        // Ekleyenler farklı olmalı; aynı kişi bir kez yüklenip N+1'i gizlerdi.
        for (int sira = 1; sira <= 5; sira++) {
            videoYaz(oda, users.create(), sira);
        }
        Long digerOda = oda(RoomType.WATCH, RoomVisibility.PUBLIC);
        videoYaz(digerOda, users.create(), 1);

        // Token sahibi, oda, üyelik ve videolar: kuyruk boyundan bağımsız dört sorgu.
        assertThat(listeninSorguSayisi(digerOda, 1)).isEqualTo(4);
        assertThat(listeninSorguSayisi(oda, 5)).isEqualTo(4);
    }

    private long listeninSorguSayisi(Long odaId, int beklenenVideo) {
        return QueryCount.during(baglam.getBean(EntityManagerFactory.class),
                () -> assertThat(basliklar(odaId)).hasSize(beklenenVideo));
    }

    private void hepsiBulunamaz(TestUser kisi, String videoYolu) {
        assertThat(send(GET, kisi, videoYolu, null)).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(send(PUT, kisi, videoYolu, govde("Yeni", 99))).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(send(PATCH, kisi, videoYolu, "{\"id\": 1}")).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(send(DELETE, kisi, videoYolu, null)).hasStatus(HttpStatus.NOT_FOUND);
    }

    /** Sahibi, bir moderatörü ve iki üyesi olan, son etkinliği eski oda. */
    private Long oda(RoomType tur, RoomVisibility gorunurluk) {
        Long yeni = rooms.create("Video Odası", sahip, tur, gorunurluk, 10, ESKI);
        rooms.addMember(yeni, moderator, RoomRole.MODERATOR);
        rooms.addMember(yeni, uye, RoomRole.MEMBER);
        rooms.addMember(yeni, ikinciUye, RoomRole.MEMBER);
        return yeni;
    }

    private Long ekle(TestUser kisi, Long odaId, String baslik) {
        MvcTestResult sonuc = send(POST, kisi, yol(odaId), govde(baslik, null));
        assertThat(sonuc).hasStatus(HttpStatus.CREATED);
        Integer id = read(sonuc, "$.id");
        return id.longValue();
    }

    /** Ucu ve kuralları atlar. */
    private void videoYaz(Long odaId, TestUser ekleyen, int sira) {
        veritabani.update("INSERT INTO video_queue_items (youtube_video_id, title, position, added_at, room_id, "
                + "added_by_id) VALUES (?, ?, ?, UTC_TIMESTAMP(6), ?, ?)", KIMLIK, "" + sira, sira, odaId, ekleyen.id());
    }

    private List<String> basliklar(Long odaId) {
        MvcTestResult liste = send(GET, sahip, yol(odaId), null);
        assertThat(liste).hasStatus(HttpStatus.OK);
        return read(liste, "$[*].title");
    }

    private List<Integer> siralar(Long odaId) {
        return read(send(GET, sahip, yol(odaId), null), "$[*].position");
    }

    private static String yol(Long odaId) {
        return "/api/rooms/" + odaId + "/videos";
    }

    private static String yol(Long odaId, Long videoId) {
        return yol(odaId) + "/" + videoId;
    }

    private static String govde(String baslik, Integer sira) {
        return "{\"youtubeVideoId\": \"" + KIMLIK + "\", \"title\": \"" + baslik + "\", \"position\": " + sira + "}";
    }
}
