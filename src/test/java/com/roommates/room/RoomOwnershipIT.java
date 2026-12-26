package com.roommates.room;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.aop.support.AopUtils;
import org.springframework.context.ApplicationContext;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import com.jayway.jsonpath.JsonPath;

import com.roommates.interview.InterviewCategory;
import com.roommates.interview.InterviewSession;
import com.roommates.interview.InterviewSessionRepository;
import com.roommates.interview.InterviewStatus;
import com.roommates.study.StudySession;
import com.roommates.study.StudySessionRepository;
import com.roommates.support.AbstractIT;
import com.roommates.support.RoomLock;
import com.roommates.support.TestUsers.TestUser;
import com.roommates.user.User;
import com.roommates.user.UserRepository;
import com.roommates.video.VideoQueueItem;
import com.roommates.video.VideoQueueItemRepository;

@MockitoSpyBean(types = RoomRepository.class)
class RoomOwnershipIT extends AbstractIT {
    private static final long OLMAYAN_ODA = 999_999_999L;
    private static final List<String> ODAYA_BAGLI_TABLOLAR = List.of(
            "room_memberships", "room_bans", "room_invites", "video_queue_items", "study_sessions", "interview_sessions",
            "messages", "playback_states");

    private ApplicationContext baglam;
    private RoomRepository odaDeposu;
    private JdbcTemplate veritabani;
    private TransactionTemplate islem;
    private TransactionTemplate ayriIslem;

    private TestUser sahip;

    @BeforeEach
    void hazirla(ApplicationContext baglam) {
        this.baglam = baglam;
        odaDeposu = baglam.getBean(RoomRepository.class);
        veritabani = new JdbcTemplate(baglam.getBean(DataSource.class));
        PlatformTransactionManager yonetici = baglam.getBean(PlatformTransactionManager.class);
        islem = new TransactionTemplate(yonetici);
        ayriIslem = new TransactionTemplate(yonetici);
        ayriIslem.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        sahip = users.create();
    }

    @Test
    void create_makesOwnerMember() {
        MvcTestResult yeni = olustur("Film Gecesi", "WATCH", "PRIVATE", 4);

        assertThat(yeni).hasStatus(HttpStatus.CREATED);
        assertThat(yeni).bodyJson().extractingPath("$.myRole").isEqualTo("OWNER");
        assertThat(yeni).bodyJson().extractingPath("$.memberCount").isEqualTo(1);
        assertThat(yeni).bodyJson().doesNotHavePath("$.closesAt");
        assertThat((String) oku(yeni, "$.lastActivityAt")).isEqualTo(oku(yeni, "$.createdAt"));

        MvcTestResult okunan = getir(sahip, id(yeni));
        assertThat(okunan).hasStatus(HttpStatus.OK);
        assertThat(okunan).bodyJson().extractingPath("$.myRole").isEqualTo("OWNER");
        assertThat(okunan).bodyJson().extractingPath("$.memberCount").isEqualTo(1);
        assertThat((String) oku(okunan, "$.lastActivityAt")).isEqualTo(oku(okunan, "$.createdAt"));
    }

    @Test
    void create_rejectsShortName() {
        MvcTestResult kisa = olustur("ab", "WATCH", "PUBLIC", 4);

        assertThat(kisa).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(kisa).bodyJson().extractingPath("$.fieldErrors[*].field").asArray().containsOnly("name");
        assertThat(olustur("abc", "WATCH", "PUBLIC", 4)).hasStatus(HttpStatus.CREATED);
    }

    @ParameterizedTest
    @ValueSource(strings = {"PUT", "PATCH"})
    void update_byNonOwner(String metot) {
        TestUser uye = users.create();
        TestUser moderator = users.create();
        Long oda = rooms.create(sahip, RoomType.WATCH, RoomVisibility.PUBLIC, 5);
        rooms.addMember(oda, uye, RoomRole.MEMBER);
        rooms.addMember(oda, moderator, RoomRole.MODERATOR);

        for (TestUser yetkisiz : List.of(uye, moderator, users.create(), users.admin())) {
            assertThat(degistir(metot, yetkisiz, oda, govde("Ele geçirildi", null, 5)))
                    .hasStatus(HttpStatus.FORBIDDEN);
            // Yetki, içerikten önce denetlenir: tip değişikliği sahibe 400 dönerdi.
            assertThat(degistir(metot, yetkisiz, oda, govde("Ele geçirildi", "STUDY", 5)))
                    .hasStatus(HttpStatus.FORBIDDEN);
        }
        assertThat((String) oku(getir(sahip, oda), "$.name")).isEqualTo("Test Odası");

        MvcTestResult sahibinki = degistir(metot, sahip, oda, govde("Yeni Ad", null, 5));
        assertThat(sahibinki).hasStatus(HttpStatus.OK);
        assertThat(sahibinki).bodyJson().extractingPath("$.name").isEqualTo("Yeni Ad");
        assertThat(sahibinki).bodyJson().extractingPath("$.myRole").isEqualTo("OWNER");
        assertThat(sahibinki).bodyJson().extractingPath("$.memberCount").isEqualTo(3);
    }

    @Test
    void missingRoom_returns404BeforeAnyOtherCheck() {
        for (TestUser kisi : List.of(sahip, users.admin())) {
            assertThat(getir(kisi, OLMAYAN_ODA)).hasStatus(HttpStatus.NOT_FOUND);
            assertThat(degistir("PUT", kisi, OLMAYAN_ODA, govde("ab", "STUDY", 5))).hasStatus(HttpStatus.NOT_FOUND);
            assertThat(degistir("PATCH", kisi, OLMAYAN_ODA, "{\"id\": 1}")).hasStatus(HttpStatus.NOT_FOUND);
            assertThat(sil(kisi, OLMAYAN_ODA)).hasStatus(HttpStatus.NOT_FOUND);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"PUT", "PATCH"})
    void update_type(String metot) {
        Long oda = rooms.create(sahip, RoomType.WATCH, RoomVisibility.PUBLIC, 5);

        MvcTestResult baskaTip = degistir(metot, sahip, oda, govde("Yeni Ad", "STUDY", 5));
        assertThat(baskaTip).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(baskaTip).bodyJson().extractingPath("$.message").isEqualTo("Oda tipi değiştirilemez");
        assertThat((String) oku(getir(sahip, oda), "$.name")).isEqualTo("Test Odası");

        assertThat(degistir(metot, sahip, oda, govde("Aynı Tip", "WATCH", 5))).hasStatus(HttpStatus.OK);
        MvcTestResult tipsiz = degistir(metot, sahip, oda, govde("Tipsiz", null, 5));
        assertThat(tipsiz).hasStatus(HttpStatus.OK);
        assertThat(tipsiz).bodyJson().extractingPath("$.type").isEqualTo("WATCH");
    }

    // PATCH gönderilmeyen alana dokunmaz; PUT ise gönderilmeyeni boşaltır (§4.5, ODA-06).
    @Test
    void description_keptByPatch_emptiedByPut() {
        Long oda = rooms.create(sahip, RoomType.WATCH, RoomVisibility.PUBLIC, 5);
        assertThat(degistir("PATCH", sahip, oda, "{\"description\": \"Kalacak\"}")).hasStatus(HttpStatus.OK);

        assertThat(degistir("PATCH", sahip, oda, "{\"name\": \"Yeni Ad\"}")).hasStatus(HttpStatus.OK);
        assertThat((String) oku(getir(sahip, oda), "$.description")).isEqualTo("Kalacak");

        assertThat(degistir("PUT", sahip, oda, govde("Yeni Ad", null, 5))).hasStatus(HttpStatus.OK);
        assertThat((String) oku(getir(sahip, oda), "$.description")).isNull();
    }

    @Test
    void patch_withId_isRefused() {
        Long oda = rooms.create(sahip, RoomType.WATCH, RoomVisibility.PUBLIC, 5);

        MvcTestResult sonuc = degistir("PATCH", sahip, oda, "{\"id\": " + oda + ", \"name\": \"Yeni Ad\"}");

        assertThat(sonuc).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(sonuc).bodyJson().extractingPath("$.message")
                .isEqualTo("Birincil anahtar (id) PATCH ile değiştirilemez");
        assertThat((String) oku(getir(sahip, oda), "$.name")).isEqualTo("Test Odası");
    }

    @Test
    void maxMembers_rules() {
        assertThat(olustur("Mülakat Üç", "INTERVIEW", "PUBLIC", 3)).hasStatus(HttpStatus.BAD_REQUEST);
        MvcTestResult mulakat = olustur("Mülakat İki", "INTERVIEW", "PUBLIC", 2);
        assertThat(mulakat).hasStatus(HttpStatus.CREATED);

        Long oda = rooms.create(sahip, RoomType.WATCH, RoomVisibility.PUBLIC, 5);
        rooms.addMember(oda, users.create(), RoomRole.MEMBER);
        rooms.addMember(oda, users.create(), RoomRole.MODERATOR);

        for (String metot : List.of("PUT", "PATCH")) {
            assertThat(degistir(metot, sahip, id(mulakat), govde("Mülakat", null, 3)))
                    .hasStatus(HttpStatus.BAD_REQUEST);
            assertThat(degistir(metot, sahip, id(mulakat), govde("Mülakat", null, 2))).hasStatus(HttpStatus.OK);

            // Üç üye var: 2'ye inilemez, 3'e inilir.
            assertThat(degistir(metot, sahip, oda, govde("Dolu Oda", null, 2))).hasStatus(HttpStatus.BAD_REQUEST);
            assertThat(degistir(metot, sahip, oda, govde("Dolu Oda", null, 3))).hasStatus(HttpStatus.OK);
            assertThat(degistir(metot, sahip, oda, govde("Dolu Oda", null, 5))).hasStatus(HttpStatus.OK);
        }
    }

    /** V4 mülakat odalarının sınırını 2'ye indirir; eski üyeleri fazla kalan oda yine düzenlenebilmelidir. */
    @Test
    void roomOverItsLimit_stillAcceptsOtherChanges() {
        Long oda = rooms.create(sahip, RoomType.INTERVIEW, RoomVisibility.PUBLIC, 2);
        rooms.addMember(oda, users.create(), RoomRole.MEMBER);
        rooms.addMember(oda, users.create(), RoomRole.MEMBER);

        assertThat(degistir("PUT", sahip, oda, govde("Yeni Ad", null, 2))).hasStatus(HttpStatus.OK);
        MvcTestResult kismi = degistir("PATCH", sahip, oda, "{\"description\": \"Yeni açıklama\"}");
        assertThat(kismi).hasStatus(HttpStatus.OK);
        assertThat(kismi).bodyJson().extractingPath("$.name").isEqualTo("Yeni Ad");
        assertThat(kismi).bodyJson().extractingPath("$.description").isEqualTo("Yeni açıklama");
        assertThat(kismi).bodyJson().extractingPath("$.memberCount").isEqualTo(3);
    }

    @Test
    void shortNameFromBefore_staysUntilItIsChanged() {
        Long oda = rooms.create("ab", sahip, RoomType.WATCH, RoomVisibility.PUBLIC, 5, Instant.now());

        assertThat((String) oku(getir(sahip, oda), "$.name")).isEqualTo("ab");
        assertThat(degistir("PATCH", sahip, oda, "{\"description\": \"Kısa adlı\"}")).hasStatus(HttpStatus.OK);
        assertThat(degistir("PUT", sahip, oda, govde("ab", null, 6))).hasStatus(HttpStatus.OK);

        for (String metot : List.of("PUT", "PATCH")) {
            MvcTestResult kisa = degistir(metot, sahip, oda, govde("xy", null, 6));
            assertThat(kisa).hasStatus(HttpStatus.BAD_REQUEST);
            assertThat(kisa).bodyJson().extractingPath("$.message").isEqualTo("Oda adı en az 3 karakter olmalı");
            assertThat(degistir(metot, sahip, oda, govde("   ", null, 6))).hasStatus(HttpStatus.BAD_REQUEST);
        }
        assertThat(degistir("PATCH", sahip, oda, govde("xyz", null, 6))).hasStatus(HttpStatus.OK);
    }

    @Test
    void update_isNotAnActivity() {
        Instant olusturma = Instant.parse("2026-12-01T10:00:00Z");
        Long oda = rooms.create("Sessiz Oda", sahip, RoomType.WATCH, RoomVisibility.PUBLIC, 5, olusturma);

        assertThat(degistir("PUT", sahip, oda, govde("Yeni Ad", null, 6))).hasStatus(HttpStatus.OK);
        assertThat(degistir("PATCH", sahip, oda, "{\"visibility\": \"PRIVATE\"}")).hasStatus(HttpStatus.OK);

        assertThat((String) oku(getir(sahip, oda), "$.lastActivityAt")).isEqualTo("2026-12-01T10:00:00Z");
    }

    @Test
    void privateRoom_hiddenFromOutsider() {
        String ad = "Gizli " + UUID.randomUUID().toString().substring(0, 8);
        TestUser uye = users.create();
        TestUser disaridan = users.create();
        Long oda = id(olustur(ad, "STUDY", "PRIVATE", 5));
        rooms.addMember(oda, uye, RoomRole.MEMBER);

        MvcTestResult yasak = getir(disaridan, oda);
        assertThat(yasak).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(yasak).bodyJson().extractingPath("$.path").isEqualTo("/api/rooms/" + oda);
        MvcTestResult liste = listele(disaridan, ad);
        assertThat((List<?>) oku(liste, "$.content")).isEmpty();
        assertThat((Integer) oku(liste, "$.totalElements")).isZero();
        // Görünürlük filtresi başkasının özel odasını açmaz.
        MvcTestResult ozeller = mvc.get().uri("/api/rooms")
                .header(HttpHeaders.AUTHORIZATION, disaridan.bearer())
                .param("q", ad).param("visibility", "PRIVATE").exchange();
        assertThat(ozeller).hasStatus(HttpStatus.OK);
        assertThat((List<?>) oku(ozeller, "$.content")).isEmpty();
        assertThat((Integer) oku(ozeller, "$.totalElements")).isZero();

        MvcTestResult uyeninGordugu = getir(uye, oda);
        assertThat(uyeninGordugu).hasStatus(HttpStatus.OK);
        assertThat(uyeninGordugu).bodyJson().extractingPath("$.myRole").isEqualTo("MEMBER");
        MvcTestResult uyeninListesi = listele(uye, ad);
        assertThat((Integer) oku(uyeninListesi, "$.totalElements")).isEqualTo(1);
        assertThat((String) oku(uyeninListesi, "$.content[0].myRole")).isEqualTo("MEMBER");
        assertThat((Integer) oku(uyeninListesi, "$.content[0].memberCount")).isEqualTo(2);
    }

    @Test
    void publicRoom_isVisibleToOutsiderWithoutRole() {
        Long oda = rooms.create(sahip, RoomType.WATCH, RoomVisibility.PUBLIC, 5);

        MvcTestResult acik = getir(users.create(), oda);

        assertThat(acik).hasStatus(HttpStatus.OK);
        assertThat(acik).bodyJson().extractingPath("$.myRole").isNull();
        assertThat(acik).bodyJson().extractingPath("$.memberCount").isEqualTo(1);
    }

    @Test
    void admin_cannotReadPrivateRoom() {
        String ad = "Gizli " + UUID.randomUUID().toString().substring(0, 8);
        TestUser yonetici = users.admin();
        Long oda = id(olustur(ad, "WATCH", "PRIVATE", 5));

        assertThat(getir(yonetici, oda)).hasStatus(HttpStatus.FORBIDDEN);
        assertThat((List<?>) oku(listele(yonetici, ad), "$.content")).isEmpty();

        rooms.addMember(oda, yonetici, RoomRole.MEMBER);
        assertThat(getir(yonetici, oda)).hasStatus(HttpStatus.OK);
        assertThat((List<?>) oku(listele(yonetici, ad), "$.content")).hasSize(1);
    }

    @Test
    void delete_byOwnerAndAdmin() {
        TestUser uye = users.create();
        TestUser moderator = users.create();
        Long oda = rooms.create(sahip, RoomType.WATCH, RoomVisibility.PRIVATE, 5);
        rooms.addMember(oda, uye, RoomRole.MEMBER);
        rooms.addMember(oda, moderator, RoomRole.MODERATOR);

        for (TestUser yetkisiz : List.of(uye, moderator, users.create())) {
            assertThat(sil(yetkisiz, oda)).hasStatus(HttpStatus.FORBIDDEN);
        }
        assertThat(sil(sahip, oda)).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(getir(sahip, oda)).hasStatus(HttpStatus.NOT_FOUND);

        Long digerOda = rooms.create(sahip, RoomType.WATCH, RoomVisibility.PRIVATE, 5);
        assertThat(sil(users.admin(), digerOda)).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(getir(sahip, digerOda)).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void delete_removesEverythingInTheRoomAndNothingElse() {
        Long oda = doluOda();
        Long komsu = doluOda();

        assertThat(sil(sahip, oda)).hasStatus(HttpStatus.NO_CONTENT);

        for (String tablo : ODAYA_BAGLI_TABLOLAR) {
            assertThat(satirSayisi(tablo, oda)).as(tablo).isZero();
            assertThat(satirSayisi(tablo, komsu)).as(tablo).isPositive();
        }
    }

    /** Odaya bağlanan yeni bir tablo listeye eklenmeden (ve silme adımı düşünülmeden) geçemez. */
    @Test
    void everyTableThatReferencesRooms_isListed() {
        List<String> baglananlar = veritabani.queryForList("SELECT DISTINCT table_name "
                + "FROM information_schema.key_column_usage WHERE table_schema = DATABASE() "
                + "AND referenced_table_schema = DATABASE() AND referenced_table_name = 'rooms'", String.class);

        assertThat(baglananlar).containsExactlyInAnyOrderElementsOf(ODAYA_BAGLI_TABLOLAR);
    }

    /** Adımlar sırayla çalışır; aynı sırayı alan iki adımın hangisinin önce geleceği belirsiz kalırdı. */
    @Test
    void roomContentRemovers_haveDistinctOrders_andMessagesComeLast() {
        List<RoomContentRemover> siliciler = baglam.getBeansOfType(RoomContentRemover.class).values().stream()
                .sorted(Comparator.comparingInt(RoomContentRemover::order))
                .toList();

        assertThat(siliciler).extracting(RoomContentRemover::order).doesNotHaveDuplicates();
        assertThat(siliciler).extracting(silici -> AopUtils.getTargetClass(silici).getSimpleName())
                .containsExactly("PlaybackRoomContentRemover", "VideoRoomContentRemover", "StudyRoomContentRemover",
                        "InterviewRoomContentRemover", "MessageRoomContentRemover");
    }

    @Test
    void delete_failureHalfway_leavesEverythingInPlace() {
        Long oda = doluOda();
        Map<String, Integer> hataAnindaKalan = new HashMap<>();
        // Son adım patlar. Servis doğrudan çağrılır: bütünlüğü çağıranın transaction'ına bağlı olmamalı.
        doAnswer(cagri -> {
            for (String tablo : ODAYA_BAGLI_TABLOLAR) {
                hataAnindaKalan.put(tablo, satirSayisi(tablo, oda));
            }
            throw new IllegalStateException("deneme hatası");
        }).when(odaDeposu).delete(any());

        assertThatThrownBy(() -> baglam.getBean(RoomDeletionService.class).delete(oda))
                .hasMessageContaining("deneme hatası");

        assertThat(hataAnindaKalan).containsOnlyKeys(ODAYA_BAGLI_TABLOLAR).allSatisfy(
                (tablo, kalan) -> assertThat(kalan).as(tablo).isZero());
        assertThat(getir(sahip, oda)).hasStatus(HttpStatus.OK);
        assertThat(satirSayisi("room_memberships", oda)).isEqualTo(2);
        for (String tablo : ODAYA_BAGLI_TABLOLAR.stream().filter(ad -> !ad.equals("room_memberships")).toList()) {
            assertThat(satirSayisi(tablo, oda)).as(tablo).isEqualTo(1);
        }
    }

    /**
     * Kilit transaction'ın ilk sorgusu olmalı: önce üyeliğe bakan kod, kilidi beklerken katılanları
     * göremez ve sınırı üye sayısının altına indirirdi.
     */
    @ParameterizedTest
    @ValueSource(strings = {"PUT", "PATCH"})
    void update_seesMembersWhoJoinedWhileItWaitedForTheLock(String metot) throws Exception {
        Long oda = rooms.create(sahip, RoomType.WATCH, RoomVisibility.PUBLIC, 5);
        TestUser ilkKatilan = users.create();
        TestUser ikinciKatilan = users.create();
        CompletableFuture<MvcTestResult> bekleyen = RoomLock.whileRequestWaits(odaDeposu, islem, oda,
                () -> degistir(metot, sahip, oda, govde("Küçülen Oda", null, 2)),
                () -> {
                    rooms.addMember(oda, ilkKatilan, RoomRole.MEMBER);
                    rooms.addMember(oda, ikinciKatilan, RoomRole.MEMBER);
                });

        assertThat(bekleyen.get(30, TimeUnit.SECONDS)).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat((Integer) oku(getir(sahip, oda), "$.maxMembers")).isEqualTo(5);
    }

    @Test
    void findByIdForUpdate_locksTheRoomButNotItsOwner() {
        Long oda = rooms.create(sahip, RoomType.WATCH, RoomVisibility.PUBLIC, 5);

        islem.executeWithoutResult(durum -> {
            assertThat(odaDeposu.findByIdForUpdate(oda)).isPresent();

            ayriIslem.executeWithoutResult(digeri -> {
                assertThat(kilitlenebilen("users", sahip.id())).containsExactly(sahip.id());
                assertThat(kilitlenebilen("rooms", oda)).isEmpty();
            });
        });
    }

    /** touch odayı kilitleyerek çağrılır; kural çiğnense bile bayat satır sahibin değişikliğini geri almamalı. */
    @Test
    void touch_doesNotUndoConcurrentSettingsChange() {
        Long oda = rooms.create(sahip, RoomType.WATCH, RoomVisibility.PUBLIC, 5);
        Instant etkinlik = Instant.parse("2026-12-20T08:30:00Z");

        islem.executeWithoutResult(durum -> {
            Room bayat = odaDeposu.findById(oda).orElseThrow();
            // Ayrı iş parçacığı: aynı parçacıkta istek bu transaction'a katılırdı.
            assertThat(CompletableFuture.supplyAsync(
                    () -> degistir("PATCH", sahip, oda, govde("Yeni Ad", null, 7))).join()).hasStatus(HttpStatus.OK);
            bayat.touch(etkinlik);
        });

        MvcTestResult sonuc = getir(sahip, oda);
        assertThat(sonuc).bodyJson().extractingPath("$.name").isEqualTo("Yeni Ad");
        assertThat(sonuc).bodyJson().extractingPath("$.maxMembers").isEqualTo(7);
        assertThat(sonuc).bodyJson().extractingPath("$.lastActivityAt").isEqualTo("2026-12-20T08:30:00Z");
    }

    /**
     * İki üyesi, bir engellisi, bir davet kodu, bir videosu, bir mesajı, bir çalışma ve bir mülakat oturumu olan
     * oda.
     */
    private Long doluOda() {
        TestUser uye = users.create();
        TestUser engelli = users.create();
        Long oda = rooms.create(sahip, RoomType.WATCH, RoomVisibility.PUBLIC, 5);
        rooms.addMember(oda, uye, RoomRole.MEMBER);
        islem.executeWithoutResult(durum -> {
            Room kayit = odaDeposu.findById(oda).orElseThrow();
            User birinci = baglam.getBean(UserRepository.class).findById(sahip.id()).orElseThrow();
            User ikinci = baglam.getBean(UserRepository.class).findById(uye.id()).orElseThrow();
            Instant simdi = Instant.now();
            veritabani.update("INSERT INTO room_bans (room_id, user_id, banned_at) VALUES (?, ?, UTC_TIMESTAMP(6))",
                    oda, engelli.id());
            veritabani.update("INSERT INTO room_invites (room_id, code, revoked, created_at) "
                    + "VALUES (?, ?, 0, UTC_TIMESTAMP(6))", oda, UUID.randomUUID().toString().substring(0, 22));
            baglam.getBean(VideoQueueItemRepository.class)
                    .save(new VideoQueueItem("dQw4w9WgXcQ", "Video", 1, kayit, ikinci, simdi));
            veritabani.update("INSERT INTO playback_states (room_id, playing, position_seconds, measured_at) "
                    + "VALUES (?, 0, 0, UTC_TIMESTAMP(6))", oda);
            veritabani.update("INSERT INTO messages (room_id, author_id, content, sent_at) "
                    + "VALUES (?, ?, 'Merhaba', UTC_TIMESTAMP(6))", oda, uye.id());
            baglam.getBean(StudySessionRepository.class).save(new StudySession("Çalışma", 25, 5, 4, kayit));
            InterviewSession mulakat = baglam.getBean(InterviewSessionRepository.class).save(new InterviewSession(
                    "Java", InterviewCategory.TECHNICAL, "Soru?", InterviewStatus.COMPLETED, simdi, kayit, birinci,
                    ikinci));
            veritabani.update("INSERT INTO interview_feedbacks (session_id, author_id, receiver_id, technical, "
                    + "communication, problem_solving, created_at) VALUES (?, ?, ?, 3, 3, 3, UTC_TIMESTAMP(6))",
                    mulakat.getId(), sahip.id(), uye.id());
        });
        return oda;
    }

    private int satirSayisi(String tablo, Long odaId) {
        return veritabani.queryForObject("SELECT COUNT(*) FROM " + tablo + " WHERE room_id = ?",
                Integer.class, odaId);
    }

    /** Satır başka bir transaction'ın kilidindeyse boş liste. */
    private List<Long> kilitlenebilen(String tablo, Long id) {
        return veritabani.queryForList("SELECT id FROM " + tablo + " WHERE id = ? FOR UPDATE SKIP LOCKED",
                Long.class, id);
    }

    private static String govde(String ad, String tip, int enFazlaUye) {
        String tipAlani = "";
        if (tip != null) {
            tipAlani = "\"type\": \"" + tip + "\", ";
        }
        return "{\"name\": \"" + ad + "\", " + tipAlani
                + "\"visibility\": \"PUBLIC\", \"maxMembers\": " + enFazlaUye + "}";
    }

    private MvcTestResult olustur(String ad, String tip, String gorunurluk, int enFazlaUye) {
        return mvc.post().uri("/api/rooms")
                .header(HttpHeaders.AUTHORIZATION, sahip.bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\": \"" + ad + "\", \"type\": \"" + tip + "\", \"visibility\": \"" + gorunurluk
                        + "\", \"maxMembers\": " + enFazlaUye + "}")
                .exchange();
    }

    private MvcTestResult getir(TestUser kisi, Long odaId) {
        return mvc.get().uri("/api/rooms/" + odaId)
                .header(HttpHeaders.AUTHORIZATION, kisi.bearer()).exchange();
    }

    private MvcTestResult listele(TestUser kisi, String ad) {
        MvcTestResult liste = mvc.get().uri("/api/rooms").param("q", ad)
                .header(HttpHeaders.AUTHORIZATION, kisi.bearer()).exchange();
        assertThat(liste).hasStatus(HttpStatus.OK);
        return liste;
    }

    private MvcTestResult degistir(String metot, TestUser kisi, Long odaId, String govde) {
        return mvc.method(HttpMethod.valueOf(metot)).uri("/api/rooms/" + odaId)
                .header(HttpHeaders.AUTHORIZATION, kisi.bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .content(govde)
                .exchange();
    }

    private MvcTestResult sil(TestUser kisi, Long odaId) {
        return mvc.delete().uri("/api/rooms/" + odaId)
                .header(HttpHeaders.AUTHORIZATION, kisi.bearer()).exchange();
    }

    private static Long id(MvcTestResult sonuc) {
        Integer id = oku(sonuc, "$.id");
        return id.longValue();
    }

    private static <T> T oku(MvcTestResult sonuc, String yol) {
        return JsonPath.read(new String(sonuc.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8), yol);
    }
}
