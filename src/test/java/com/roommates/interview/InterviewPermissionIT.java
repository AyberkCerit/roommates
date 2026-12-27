package com.roommates.interview;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.HttpMethod.DELETE;
import static org.springframework.http.HttpMethod.GET;
import static org.springframework.http.HttpMethod.PATCH;
import static org.springframework.http.HttpMethod.POST;
import static org.springframework.http.HttpMethod.PUT;

import java.time.Instant;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import javax.sql.DataSource;

import jakarta.persistence.EntityManagerFactory;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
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

/** Odalarda ikiden fazla üye vardır: vizeden kalan mülakat odaları böyledir ve kurallar onlarda da geçerlidir. */
@MockitoSpyBean(types = RoomRepository.class)
class InterviewPermissionIT extends AbstractIT {
    private static final String YOL = "/api/interview-sessions";
    private static final long OLMAYAN = 999_999_999L;
    private static final Instant ESKI = Instant.parse("2026-12-01T10:00:00Z");
    private static final String ZAMAN = "2027-01-10T10:00:00Z";

    private ApplicationContext baglam;
    private RoomRepository odaDeposu;
    private JdbcTemplate veritabani;
    private TransactionTemplate islem;

    private TestUser sahip;
    private TestUser mulakatci;
    private TestUser aday;
    private TestUser disaridan;
    private Long oda;

    @BeforeEach
    void hazirla(ApplicationContext baglam) {
        this.baglam = baglam;
        odaDeposu = baglam.getBean(RoomRepository.class);
        veritabani = new JdbcTemplate(baglam.getBean(DataSource.class));
        islem = new TransactionTemplate(baglam.getBean(PlatformTransactionManager.class));
        sahip = users.create();
        mulakatci = users.create();
        aday = users.create();
        disaridan = users.create();
        oda = oda(RoomType.INTERVIEW, RoomVisibility.PUBLIC);
    }

    @ParameterizedTest
    @ValueSource(strings = {"PUBLIC", "PRIVATE"})
    void nonMember_isForbiddenEverywhere(RoomVisibility gorunurluk) {
        Long hedefOda = oda(RoomType.INTERVIEW, gorunurluk);
        Long oturum = olustur(hedefOda, "Java", ZAMAN);

        for (TestUser yabanci : List.of(disaridan, users.admin())) {
            assertThat(send(GET, yabanci, YOL + "?roomId=" + hedefOda, null)).hasStatus(HttpStatus.FORBIDDEN);
            assertThat(send(GET, yabanci, yol(oturum), null)).hasStatus(HttpStatus.FORBIDDEN);
            assertThat(send(POST, yabanci, YOL, govde(hedefOda, mulakatci.id(), aday.id(), "Yeni", "SCHEDULED")))
                    .hasStatus(HttpStatus.FORBIDDEN);
            assertThat(send(PUT, yabanci, yol(oturum), govde(null, mulakatci.id(), aday.id(), "Yeni", "SCHEDULED")))
                    .hasStatus(HttpStatus.FORBIDDEN);
            assertThat(send(PATCH, yabanci, yol(oturum), "{\"topic\": \"Yeni\"}")).hasStatus(HttpStatus.FORBIDDEN);
            assertThat(send(DELETE, yabanci, yol(oturum), null)).hasStatus(HttpStatus.FORBIDDEN);
        }
        assertThat(konular(sahip, "?roomId=" + hedefOda)).containsExactly("Java");
    }

    @Test
    void missingRoomOrSession_isNotFound() {
        String govde = govde(OLMAYAN, mulakatci.id(), mulakatci.id(), "Yeni", "SCHEDULED");
        for (TestUser kisi : List.of(mulakatci, disaridan, users.admin())) {
            assertThat(send(GET, kisi, YOL + "?roomId=" + OLMAYAN, null)).hasStatus(HttpStatus.NOT_FOUND);
            assertThat(send(POST, kisi, YOL, govde)).hasStatus(HttpStatus.NOT_FOUND);
            assertThat(send(GET, kisi, yol(OLMAYAN), null)).hasStatus(HttpStatus.NOT_FOUND);
            assertThat(send(PUT, kisi, yol(OLMAYAN), govde)).hasStatus(HttpStatus.NOT_FOUND);
            assertThat(send(PATCH, kisi, yol(OLMAYAN), "{\"id\": 1}")).hasStatus(HttpStatus.NOT_FOUND);
            assertThat(send(DELETE, kisi, yol(OLMAYAN), null)).hasStatus(HttpStatus.NOT_FOUND);
        }
    }

    @Test
    void anyMember_createsAndReads() {
        TestUser ucuncuUye = ucuncuUye();

        MvcTestResult yeni = send(POST, ucuncuUye, YOL,
                govde(oda, mulakatci.id(), aday.id(), "Java", "SCHEDULED"));
        assertThat(yeni).hasStatus(HttpStatus.CREATED);
        assertThat((String) read(yeni, "$.interviewerUsername")).isEqualTo(mulakatci.username());
        assertThat((String) read(yeni, "$.candidateUsername")).isEqualTo(aday.username());
        assertThat((String) read(yeni, "$.questionRound1")).startsWith("Java bağlamında: ");

        Integer id = read(yeni, "$.id");
        assertThat(send(GET, ucuncuUye, yol(id.longValue()), null)).hasStatus(HttpStatus.OK);
        assertThat(konular(ucuncuUye, "?roomId=" + oda)).containsExactly("Java");
    }

    @Test
    void create_participantsMustBeDifferentMembers() {
        for (String govde : List.of(
                govde(oda, disaridan.id(), aday.id(), "Java", "SCHEDULED"),
                govde(oda, mulakatci.id(), disaridan.id(), "Java", "SCHEDULED"))) {
            MvcTestResult sonuc = send(POST, mulakatci, YOL, govde);
            assertThat(sonuc).hasStatus(HttpStatus.BAD_REQUEST);
            assertThat((String) read(sonuc, "$.message")).isEqualTo("Mülakatçı ve aday odanın üyesi olmalı");
        }
        assertThat(send(POST, mulakatci, YOL, govde(oda, aday.id(), aday.id(), "Java", "SCHEDULED")))
                .hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(konular(sahip, "?roomId=" + oda)).isEmpty();
        assertThat(rooms.lastActivity(oda)).isEqualTo(ESKI);
    }

    /** Kullanıcının olmadığını yalnız yazma yetkisi olan öğrenir; diğerleri 403 alır. */
    @ParameterizedTest
    @ValueSource(strings = {"POST", "PUT", "PATCH"})
    void missingParticipant_isNotFoundAfterThePermissionCheck(HttpMethod metot) {
        Long oturum = olustur(oda, "Java", ZAMAN);
        String hedef = yol(oturum);
        List<TestUser> yetkisizler = List.of(disaridan, users.admin(), ucuncuUye());
        if (metot == POST) {
            hedef = YOL;
            yetkisizler = List.of(disaridan, users.admin());
        }

        for (String govde : List.of(
                govde(oda, OLMAYAN, aday.id(), "Yeni", "SCHEDULED"),
                govde(oda, mulakatci.id(), OLMAYAN, "Yeni", "SCHEDULED"))) {
            MvcTestResult sonuc = send(metot, mulakatci, hedef, govde);
            assertThat(sonuc).hasStatus(HttpStatus.NOT_FOUND);
            assertThat((String) read(sonuc, "$.message")).isEqualTo("Kullanıcı bulunamadı: id=" + OLMAYAN);
            for (TestUser yetkisiz : yetkisizler) {
                assertThat(send(metot, yetkisiz, hedef, govde)).hasStatus(HttpStatus.FORBIDDEN);
            }
        }
        assertThat(konular(sahip, "?roomId=" + oda)).containsExactly("Java");
    }

    @Test
    void create_onlyInInterviewRoom() {
        Long izlemeOdasi = oda(RoomType.WATCH, RoomVisibility.PUBLIC);
        String govde = govde(izlemeOdasi, mulakatci.id(), aday.id(), "Java", "SCHEDULED");

        assertThat(send(POST, mulakatci, YOL, govde)).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(send(POST, disaridan, YOL, govde)).hasStatus(HttpStatus.FORBIDDEN);
    }

    @Test
    void onlyTheTwoParticipants_updateAndDelete() {
        TestUser moderator = users.create();
        rooms.addMember(oda, moderator, RoomRole.MODERATOR);
        Long oturum = olustur(oda, "Java", ZAMAN);
        String govde = govde(null, mulakatci.id(), aday.id(), "Yeni", "SCHEDULED");

        for (TestUser katilimciOlmayan : List.of(ucuncuUye(), moderator, sahip)) {
            assertThat(send(PUT, katilimciOlmayan, yol(oturum), govde)).hasStatus(HttpStatus.FORBIDDEN);
            // Yetki, içerikten önce denetlenir: aynı istek katılımcıya 400 dönerdi.
            assertThat(send(PATCH, katilimciOlmayan, yol(oturum), "{\"id\": 1}")).hasStatus(HttpStatus.FORBIDDEN);
            assertThat(send(DELETE, katilimciOlmayan, yol(oturum), null)).hasStatus(HttpStatus.FORBIDDEN);
        }
        assertThat(send(PATCH, aday, yol(oturum), "{\"id\": 1}")).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(konular(sahip, "?roomId=" + oda)).containsExactly("Java");

        for (TestUser katilimci : List.of(mulakatci, aday)) {
            Long kendiOturumu = olustur(oda, "Java", ZAMAN);
            assertThat(send(PUT, katilimci, yol(kendiOturumu), govde)).hasStatus(HttpStatus.OK);
            MvcTestResult kismi = send(PATCH, katilimci, yol(kendiOturumu), "{\"questionRound1\": \"Yeni soru\"}");
            assertThat(kismi).hasStatus(HttpStatus.OK);
            assertThat((String) read(kismi, "$.topic")).isEqualTo("Yeni");
            assertThat((String) read(kismi, "$.questionRound1")).isEqualTo("Yeni soru");
            assertThat(send(DELETE, katilimci, yol(kendiOturumu), null)).hasStatus(HttpStatus.NO_CONTENT);
            assertThat(send(GET, katilimci, yol(kendiOturumu), null)).hasStatus(HttpStatus.NOT_FOUND);
        }
    }

    /** Bir katılımcı ayrılınca oturum diğeri için donmaz; ayrılan ise artık hiçbir şey yapamaz. */
    @ParameterizedTest
    @ValueSource(strings = {"PUT", "PATCH"})
    void update_afterOneParticipantLeft(HttpMethod metot) {
        TestUser ucuncuUye = ucuncuUye();
        Long oturum = olustur(oda, "Java", ZAMAN);
        rooms.removeMember(oda, aday);

        assertThat(send(metot, aday, yol(oturum), govde(null, mulakatci.id(), aday.id(), "Yeni", "SCHEDULED")))
                .hasStatus(HttpStatus.FORBIDDEN);
        assertThat(send(DELETE, aday, yol(oturum), null)).hasStatus(HttpStatus.FORBIDDEN);

        MvcTestResult ayniKisiler = send(metot, mulakatci, yol(oturum),
                govde(null, mulakatci.id(), aday.id(), "Yeni", "SCHEDULED"));
        assertThat(ayniKisiler).hasStatus(HttpStatus.OK);
        assertThat((String) read(ayniKisiler, "$.topic")).isEqualTo("Yeni");
        assertThat((String) read(ayniKisiler, "$.candidateUsername")).isEqualTo(aday.username());

        for (Long gecersizAday : List.of(disaridan.id(), mulakatci.id())) {
            assertThat(send(metot, mulakatci, yol(oturum),
                    govde(null, mulakatci.id(), gecersizAday, "Geçersiz", "SCHEDULED")))
                    .hasStatus(HttpStatus.BAD_REQUEST);
        }
        assertThat(send(metot, mulakatci, yol(oturum), govde(null, disaridan.id(), aday.id(), "Geçersiz", "SCHEDULED")))
                .hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(konular(sahip, "?roomId=" + oda)).containsExactly("Yeni");

        MvcTestResult yeniAday = send(metot, mulakatci, yol(oturum),
                govde(null, mulakatci.id(), ucuncuUye.id(), "Yeni", "SCHEDULED"));
        assertThat(yeniAday).hasStatus(HttpStatus.OK);
        assertThat((String) read(yeniAday, "$.candidateUsername")).isEqualTo(ucuncuUye.username());
    }

    /** Yoksa aday kendini mülakatçı yapıp koçun verdiği beklenen cevabı okurdu (D14). */
    @ParameterizedTest
    @ValueSource(strings = {"PUT", "PATCH"})
    void participants_areChangedOnlyByTheInterviewer(HttpMethod metot) {
        TestUser ucuncuUye = ucuncuUye();
        Long oturum = olustur(oda, "Java", ZAMAN);

        // Yetki, yeni kişinin geçerliliğinden önce denetlenir.
        for (Long[] kisiler : new Long[][] {
                {aday.id(), mulakatci.id()}, {ucuncuUye.id(), aday.id()}, {mulakatci.id(), ucuncuUye.id()},
                {aday.id(), aday.id()}, {OLMAYAN, aday.id()}, {mulakatci.id(), disaridan.id()}}) {
            MvcTestResult deneme = send(metot, aday, yol(oturum),
                    govde(null, kisiler[0], kisiler[1], "Geçersiz", "SCHEDULED"));
            assertThat(deneme).hasStatus(HttpStatus.FORBIDDEN);
            assertThat((String) read(deneme, "$.message"))
                    .isEqualTo("Mülakatçıyı ve adayı yalnız oturumun mülakatçısı değiştirebilir");
        }
        assertThat(katilimcilar(oturum)).containsExactly(mulakatci.username(), aday.username());
        assertThat(konular(sahip, "?roomId=" + oda)).containsExactly("Java");

        assertThat(send(metot, mulakatci, yol(oturum),
                govde(null, aday.id(), mulakatci.id(), "Yer değişti", "SCHEDULED"))).hasStatus(HttpStatus.OK);
        assertThat(katilimcilar(oturum)).containsExactly(aday.username(), mulakatci.username());
        // Hak, yeni mülakatçıya geçmiştir.
        assertThat(send(metot, mulakatci, yol(oturum),
                govde(null, mulakatci.id(), aday.id(), "Geçersiz", "SCHEDULED"))).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(send(metot, aday, yol(oturum),
                govde(null, mulakatci.id(), aday.id(), "Geri döndü", "SCHEDULED"))).hasStatus(HttpStatus.OK);
    }

    @ParameterizedTest
    @CsvSource({"PUT, ROUND_1", "PUT, ROUND_2", "PATCH, ROUND_1", "PATCH, ROUND_2"})
    void participants_areFixedOnceTheInterviewStarts(HttpMethod metot, InterviewStatus durum) {
        Long oturum = olustur(oda, "Java", ZAMAN);
        assertThat(send(PATCH, mulakatci, yol(oturum), "{\"status\": \"ROUND_1\"}")).hasStatus(HttpStatus.OK);
        TestUser turunMulakatcisi = mulakatci;
        TestUser digeri = aday;
        if (durum == InterviewStatus.ROUND_2) {
            assertThat(send(PATCH, mulakatci, yol(oturum), "{\"status\": \"ROUND_2\"}")).hasStatus(HttpStatus.OK);
            turunMulakatcisi = aday;
            digeri = mulakatci;
        }

        // Aynı istekle durumu geri almak da kuralı aşmaz: oturumun o anki durumuna bakılır.
        for (String yeniDurum : List.of(durum.name(), "SCHEDULED")) {
            String yerDegisimi = govde(null, aday.id(), mulakatci.id(), "Geçersiz", yeniDurum);
            MvcTestResult deneme = send(metot, turunMulakatcisi, yol(oturum), yerDegisimi);
            assertThat(deneme).hasStatus(HttpStatus.BAD_REQUEST);
            assertThat((String) read(deneme, "$.message"))
                    .isEqualTo("Mülakatçı ve aday yalnız mülakat başlamadan değiştirilebilir");
            assertThat(send(metot, digeri, yol(oturum), yerDegisimi)).hasStatus(HttpStatus.FORBIDDEN);
        }
        assertThat(katilimcilar(oturum)).containsExactly(mulakatci.username(), aday.username());
        assertThat(konular(sahip, "?roomId=" + oda)).containsExactly("Java");
    }

    @ParameterizedTest
    @ValueSource(strings = {"PUT", "PATCH"})
    void session_cannotMoveToAnotherRoom(HttpMethod metot) {
        Long digerOda = oda(RoomType.INTERVIEW, RoomVisibility.PUBLIC);
        Long oturum = olustur(oda, "Java", ZAMAN);

        for (Long hedef : List.of(digerOda, OLMAYAN)) {
            MvcTestResult tasima = send(metot, mulakatci, yol(oturum),
                    govde(hedef, mulakatci.id(), aday.id(), "Taşınan", "ROUND_1"));
            assertThat(tasima).hasStatus(HttpStatus.BAD_REQUEST);
            assertThat((String) read(tasima, "$.message")).isEqualTo("Oturum başka odaya taşınamaz");
        }
        assertThat(konular(sahip, "?roomId=" + oda)).containsExactly("Java");
        assertThat(konular(sahip, "?roomId=" + digerOda)).isEmpty();

        for (Long ayniOda : new Long[] {oda, null}) {
            assertThat(send(metot, mulakatci, yol(oturum),
                    govde(ayniOda, mulakatci.id(), aday.id(), "Yerinde", "SCHEDULED"))).hasStatus(HttpStatus.OK);
        }
    }

    @Test
    void list_withoutRoomId_onlyMyRooms() {
        TestUser komsu = users.create();
        Long komsuOda = rooms.create(komsu, RoomType.INTERVIEW, RoomVisibility.PUBLIC, 5);
        rooms.addMember(komsuOda, aday, RoomRole.MEMBER);
        olustur(oda, "Benim", ZAMAN);
        assertThat(send(POST, komsu, YOL, govde(komsuOda, komsu.id(), aday.id(), "Komşunun", "SCHEDULED")))
                .hasStatus(HttpStatus.CREATED);

        assertThat(konular(sahip, "")).containsExactly("Benim");
        assertThat(konular(komsu, "")).containsExactly("Komşunun");
        assertThat(konular(aday, "")).containsExactly("Komşunun", "Benim");
        for (TestUser odasiz : List.of(disaridan, users.admin())) {
            MvcTestResult bos = send(GET, odasiz, YOL, null);
            assertThat((List<?>) read(bos, "$.content")).isEmpty();
            assertThat((Integer) read(bos, "$.totalElements")).isZero();
        }

        // Oturumun katılımcısı olmak yetmez; odanın üyesi olmak gerekir.
        rooms.removeMember(oda, aday);
        assertThat(konular(aday, "")).containsExactly("Komşunun");
    }

    @Test
    void list_filtersSortsAndPages() {
        Long digerOda = oda(RoomType.INTERVIEW, RoomVisibility.PRIVATE);
        Long baslayan = olustur(oda, "ikinci", "2027-01-02T10:00:00Z");
        olustur(oda, "üçüncü", "2027-01-03T10:00:00Z");
        olustur(oda, "birinci", "2027-01-01T10:00:00Z");
        olustur(digerOda, "dördüncü", "2027-01-04T10:00:00Z");
        assertThat(send(PATCH, mulakatci, yol(baslayan), "{\"status\": \"ROUND_1\"}")).hasStatus(HttpStatus.OK);

        assertThat(konular(sahip, "")).containsExactly("dördüncü", "üçüncü", "ikinci", "birinci");
        assertThat(konular(sahip, "?roomId=" + oda + "&sort=scheduledAt,asc"))
                .containsExactly("birinci", "ikinci", "üçüncü");
        assertThat(konular(sahip, "?roomId=" + oda + "&sort=id,asc"))
                .containsExactly("ikinci", "üçüncü", "birinci");
        assertThat(konular(sahip, "?status=ROUND_1")).containsExactly("ikinci");
        assertThat(konular(sahip, "?roomId=" + digerOda + "&status=ROUND_1")).isEmpty();

        MvcTestResult ikinciSayfa = send(GET, sahip, YOL + "?roomId=" + oda + "&size=2&page=1", null);
        assertThat((List<String>) read(ikinciSayfa, "$.content[*].topic")).containsExactly("birinci");
        assertThat((Integer) read(ikinciSayfa, "$.totalElements")).isEqualTo(3);
        assertThat((Integer) read(ikinciSayfa, "$.totalPages")).isEqualTo(2);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "sort=topic,asc|Bu alana göre sıralanamaz; izin verilenler: id, scheduledAt",
            "size=101|size 1 ile 100 arasında olmalı",
            "status=IN_PROGRESS|status parametresi geçersiz",
            "status=KRAL|status parametresi geçersiz"})
    void list_invalidParameter(String sorgu, String mesaj) {
        MvcTestResult sonuc = send(GET, sahip, YOL + "?" + sorgu, null);

        assertThat(sonuc).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat((String) read(sonuc, "$.message")).isEqualTo(mesaj);
    }

    @Test
    void list_hasNoNPlusOne() {
        // Kişiler ve odalar farklı olmalı; aynı kayıt bir kez yüklenip N+1'i gizlerdi.
        for (int i = 0; i < 5; i++) {
            mulakatci = users.create();
            aday = users.create();
            olustur(oda(RoomType.INTERVIEW, RoomVisibility.PRIVATE), "Oturum " + i, ZAMAN);
        }

        // Token sahibi, sayfa ve toplam: sayfa boyundan bağımsız üç sorgu.
        assertThat(listeninSorguSayisi(1)).isEqualTo(3);
        assertThat(listeninSorguSayisi(5)).isEqualTo(3);
    }

    @Test
    void onlyCreatingAndChangingStatus_areActivity() {
        Long oturum = olustur(oda, "Java", ZAMAN);
        assertThat(rooms.lastActivity(oda)).isAfter(ESKI);

        rooms.setLastActivity(oda, ESKI);
        assertThat(send(PUT, mulakatci, yol(oturum), govde(oda, aday.id(), mulakatci.id(), "Yeni", "SCHEDULED")))
                .hasStatus(HttpStatus.OK);
        // Soru da gönderilir: yeni konu yoksa yeni soru seçtirir ve aşağıdaki PUT saklanan soruyu yineleyemezdi.
        assertThat(send(PATCH, aday, yol(oturum), "{\"topic\": \"Yine yeni\", \"questionRound1\": \"Soru?\", "
                + "\"scheduledAt\": \"2027-02-01T10:00:00Z\"}")).hasStatus(HttpStatus.OK);
        assertThat(rooms.lastActivity(oda)).isEqualTo(ESKI);

        // PUT'ta saklanan değerler yinelenir, yalnız durum ilerler.
        assertThat(send(PATCH, aday, yol(oturum), "{\"status\": \"ROUND_1\"}")).hasStatus(HttpStatus.OK);
        assertThat(rooms.lastActivity(oda)).isAfter(ESKI);

        rooms.setLastActivity(oda, ESKI);
        assertThat(send(PUT, aday, yol(oturum), govde(null, aday.id(), mulakatci.id(), "Yine yeni", "ROUND_2",
                "2027-02-01T10:00:00Z"))).hasStatus(HttpStatus.OK);
        assertThat(rooms.lastActivity(oda)).isAfter(ESKI);

        rooms.setLastActivity(oda, ESKI);
        assertThat(send(PATCH, mulakatci, yol(oturum), "{\"status\": \"COMPLETED\"}")).hasStatus(HttpStatus.OK);
        assertThat(rooms.lastActivity(oda)).isAfter(ESKI);

        rooms.setLastActivity(oda, ESKI);
        assertThat(send(DELETE, aday, yol(oturum), null)).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(rooms.lastActivity(oda)).isEqualTo(ESKI);
    }

    /** Oda id'si kilitten önce okunur; o okuma sonrakilerin anlık görüntüsünü dondurmamalı. */
    @ParameterizedTest
    @ValueSource(strings = {"PUT", "PATCH", "DELETE"})
    void write_seesRemovalMadeWhileItWaitedForTheLock(HttpMethod metot) throws Exception {
        Long oturum = olustur(oda, "Java", ZAMAN);

        CompletableFuture<MvcTestResult> bekleyen = RoomLock.whileRequestWaits(odaDeposu, islem, oda,
                () -> send(metot, aday, yol(oturum), govde(null, mulakatci.id(), aday.id(), "Yeni", "SCHEDULED")),
                () -> rooms.removeMember(oda, aday));

        assertThat(bekleyen.get(30, TimeUnit.SECONDS)).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(konular(sahip, "?roomId=" + oda)).containsExactly("Java");
    }

    /** Oturumun kendisi de kilitten sonra okunur; bayat kopyada eski aday hâlâ katılımcı görünürdü. */
    @ParameterizedTest
    @ValueSource(strings = {"PUT", "PATCH", "DELETE"})
    void write_seesParticipantReplacedWhileItWaitedForTheLock(HttpMethod metot) throws Exception {
        Long oturum = olustur(oda, "Java", ZAMAN);
        TestUser yeniAday = ucuncuUye();

        CompletableFuture<MvcTestResult> bekleyen = RoomLock.whileRequestWaits(odaDeposu, islem, oda,
                () -> send(metot, aday, yol(oturum), govde(null, mulakatci.id(), aday.id(), "Yeni", "SCHEDULED")),
                () -> veritabani.update("UPDATE interview_sessions SET candidate_id = ? WHERE id = ?",
                        yeniAday.id(), oturum));

        assertThat(bekleyen.get(30, TimeUnit.SECONDS)).hasStatus(HttpStatus.FORBIDDEN);
        assertThat((String) read(send(GET, sahip, yol(oturum), null), "$.candidateUsername"))
                .isEqualTo(yeniAday.username());
    }

    @Test
    void create_seesRemovalMadeWhileItWaitedForTheLock() throws Exception {
        CompletableFuture<MvcTestResult> bekleyen = RoomLock.whileRequestWaits(odaDeposu, islem, oda,
                () -> send(POST, mulakatci, YOL, govde(oda, mulakatci.id(), aday.id(), "Java", "SCHEDULED")),
                () -> rooms.removeMember(oda, aday));

        assertThat(bekleyen.get(30, TimeUnit.SECONDS)).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(konular(sahip, "?roomId=" + oda)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"PUT", "PATCH", "DELETE"})
    void write_toRoomDeletedWhileItWaited_isNotFound(HttpMethod metot) throws Exception {
        Long oturum = olustur(oda, "Java", ZAMAN);

        CompletableFuture<MvcTestResult> bekleyen = RoomLock.whileRequestWaits(odaDeposu, islem, oda,
                () -> send(metot, aday, yol(oturum), govde(null, mulakatci.id(), aday.id(), "Yeni", "SCHEDULED")),
                () -> baglam.getBean(RoomDeletionService.class).delete(oda));

        assertThat(bekleyen.get(30, TimeUnit.SECONDS)).hasStatus(HttpStatus.NOT_FOUND);
    }

    /** Soru konuyu taşır: yeni konu eski soruyla kalmaz, soru gönderilmişse o kullanılır. */
    @Test
    void newTopicWithoutQuestion_choosesANewQuestion() {
        Long oturum = olustur(oda, "Java", ZAMAN);
        String ilk = read(send(GET, mulakatci, yol(oturum), null), "$.questionRound1");

        MvcTestResult ayniKonu = send(PATCH, mulakatci, yol(oturum), "{\"topic\": \"Java\"}");
        assertThat((String) read(ayniKonu, "$.questionRound1")).isEqualTo(ilk);

        MvcTestResult yeniKonu = send(PATCH, mulakatci, yol(oturum), "{\"topic\": \"Redis\"}");
        assertThat((String) read(yeniKonu, "$.questionRound1")).startsWith("Redis bağlamında: ");

        MvcTestResult sorulu = send(PATCH, mulakatci, yol(oturum),
                "{\"topic\": \"Kafka\", \"questionRound1\": \"Elle yazılan soru?\"}");
        assertThat((String) read(sorulu, "$.questionRound1")).isEqualTo("Elle yazılan soru?");
    }

    /** Turları sırayla o turun mülakatçısı ilerletir; ikinci turun sorusu ilkinden farklıdır. */
    @Test
    void rounds_overHttp() {
        Long oturum = olustur(oda, "Java", ZAMAN);
        assertThat((Object) read(send(GET, sahip, yol(oturum), null), "$.questionRound2")).isNull();
        adim(mulakatci, oturum, "ROUND_1", HttpStatus.OK);
        adim(aday, oturum, "ROUND_2", HttpStatus.FORBIDDEN);
        adim(mulakatci, oturum, "COMPLETED", HttpStatus.BAD_REQUEST);
        adim(mulakatci, oturum, "SCHEDULED", HttpStatus.BAD_REQUEST);

        MvcTestResult ikinciTur = send(PATCH, mulakatci, yol(oturum), "{\"status\": \"ROUND_2\"}");
        assertThat(ikinciTur).hasStatus(HttpStatus.OK);
        String soru = read(ikinciTur, "$.questionRound2");
        assertThat(soru).startsWith("Java bağlamında: ")
                .isNotEqualTo(read(ikinciTur, "$.questionRound1"));

        adim(mulakatci, oturum, "COMPLETED", HttpStatus.FORBIDDEN);
        adim(aday, oturum, "COMPLETED", HttpStatus.OK);
        for (TestUser katilimci : List.of(mulakatci, aday)) {
            adim(katilimci, oturum, "COMPLETED", HttpStatus.BAD_REQUEST);
            assertThat(send(DELETE, katilimci, yol(oturum), null)).hasStatus(HttpStatus.BAD_REQUEST);
        }
        MvcTestResult biten = send(GET, sahip, yol(oturum), null);
        assertThat((String) read(biten, "$.status")).isEqualTo("COMPLETED");
        assertThat((String) read(biten, "$.questionRound2")).isEqualTo(soru);
    }

    /** Ayrılan hiçbir şey yapamaz; kalan yalnız sıra kendisindeyse ilerletir. */
    @Test
    void rounds_afterAParticipantLeft() {
        Long ilkTurda = olustur(oda, "Java", ZAMAN);
        adim(mulakatci, ilkTurda, "ROUND_1", HttpStatus.OK);
        Long ikinciTurda = olustur(oda, "Java", ZAMAN);
        adim(mulakatci, ikinciTurda, "ROUND_1", HttpStatus.OK);
        adim(mulakatci, ikinciTurda, "ROUND_2", HttpStatus.OK);
        rooms.removeMember(oda, mulakatci);

        adim(mulakatci, ilkTurda, "ROUND_2", HttpStatus.FORBIDDEN);
        adim(aday, ilkTurda, "ROUND_2", HttpStatus.FORBIDDEN);
        adim(aday, ikinciTurda, "COMPLETED", HttpStatus.OK);
    }

    /** Aynı adımı bekleyen istek, adım atılmışsa onu yinelemez: ikinci soru ve etkinlik zamanı korunur. */
    @Test
    void step_takenWhileWaitingForTheLock_isNotRepeated() throws Exception {
        Long oturum = olustur(oda, "Java", ZAMAN);
        adim(mulakatci, oturum, "ROUND_1", HttpStatus.OK);
        rooms.setLastActivity(oda, ESKI);

        CompletableFuture<MvcTestResult> bekleyen = RoomLock.whileRequestWaits(odaDeposu, islem, oda,
                () -> send(PATCH, mulakatci, yol(oturum), "{\"status\": \"ROUND_2\"}"),
                () -> veritabani.update("UPDATE interview_sessions SET status = 'ROUND_2', "
                        + "question_round2 = 'İlk seçilen' WHERE id = ?", oturum));

        MvcTestResult cevap = bekleyen.get(30, TimeUnit.SECONDS);
        assertThat(cevap).hasStatus(HttpStatus.OK);
        assertThat((String) read(cevap, "$.questionRound2")).isEqualTo("İlk seçilen");
        assertThat(rooms.lastActivity(oda)).isEqualTo(ESKI);
    }

    /** Beklerken tur ilerlediyse eski turun mülakatçısı artık ilerletemez. */
    @Test
    void step_byTheInterviewerOfARoundThatEndedWhileWaiting_isForbidden() throws Exception {
        Long oturum = olustur(oda, "Java", ZAMAN);

        CompletableFuture<MvcTestResult> bekleyen = RoomLock.whileRequestWaits(odaDeposu, islem, oda,
                () -> send(PATCH, mulakatci, yol(oturum), "{\"status\": \"ROUND_1\"}"),
                () -> veritabani.update("UPDATE interview_sessions SET status = 'ROUND_2' WHERE id = ?", oturum));

        assertThat(bekleyen.get(30, TimeUnit.SECONDS)).hasStatus(HttpStatus.FORBIDDEN);
    }

    private void adim(TestUser kisi, Long oturum, String durum, HttpStatus beklenen) {
        assertThat(send(PATCH, kisi, yol(oturum), "{\"status\": \"" + durum + "\"}")).hasStatus(beklenen);
    }

    private long listeninSorguSayisi(int sayfaBoyu) {
        return QueryCount.during(baglam.getBean(EntityManagerFactory.class),
                () -> assertThat(konular(sahip, "?size=" + sayfaBoyu)).hasSize(sayfaBoyu));
    }

    /** Sahibi ile o anki mülakatçı ve adayın üyesi olduğu, son etkinliği eski oda. */
    private Long oda(RoomType tur, RoomVisibility gorunurluk) {
        Long yeni = rooms.create("Mülakat Odası", sahip, tur, gorunurluk, 10, ESKI);
        rooms.addMember(yeni, mulakatci, RoomRole.MEMBER);
        rooms.addMember(yeni, aday, RoomRole.MEMBER);
        return yeni;
    }

    private TestUser ucuncuUye() {
        TestUser kisi = users.create();
        rooms.addMember(oda, kisi, RoomRole.MEMBER);
        return kisi;
    }

    /** Mülakatçının açtığı oturum. */
    private Long olustur(Long odaId, String konu, String zaman) {
        MvcTestResult sonuc = send(POST, mulakatci, YOL,
                govde(odaId, mulakatci.id(), aday.id(), konu, "SCHEDULED", zaman));
        assertThat(sonuc).hasStatus(HttpStatus.CREATED);
        Integer id = read(sonuc, "$.id");
        return id.longValue();
    }

    private List<String> konular(TestUser kisi, String sorgu) {
        MvcTestResult liste = send(GET, kisi, YOL + sorgu, null);
        assertThat(liste).hasStatus(HttpStatus.OK);
        return read(liste, "$.content[*].topic");
    }

    /** Mülakatçının ve adayın kullanıcı adı. */
    private List<String> katilimcilar(Long oturum) {
        MvcTestResult cevap = send(GET, sahip, yol(oturum), null);
        return List.of(read(cevap, "$.interviewerUsername"), read(cevap, "$.candidateUsername"));
    }

    private static String yol(Long oturumId) {
        return YOL + "/" + oturumId;
    }

    private static String govde(Long odaId, Long mulakatciId, Long adayId, String konu, String durum) {
        return govde(odaId, mulakatciId, adayId, konu, durum, ZAMAN);
    }

    /** PUT için eksiksiz gövde; POST ve PATCH de kabul eder. */
    private static String govde(Long odaId, Long mulakatciId, Long adayId, String konu, String durum,
                                String zaman) {
        return "{\"roomId\": " + odaId + ", \"interviewerId\": " + mulakatciId + ", \"candidateId\": " + adayId
                + ", \"topic\": \"" + konu + "\", \"category\": \"TECHNICAL\", \"questionRound1\": \"Soru?\", "
                + "\"status\": \"" + durum + "\", \"scheduledAt\": \"" + zaman + "\"}";
    }
}
