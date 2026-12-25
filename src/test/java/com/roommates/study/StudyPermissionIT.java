package com.roommates.study;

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

@MockitoSpyBean(types = RoomRepository.class)
class StudyPermissionIT extends AbstractIT {
    private static final String YOL = "/api/study-sessions";
    private static final long OLMAYAN = 999_999_999L;
    private static final Instant ESKI = Instant.parse("2026-12-01T10:00:00Z");

    private ApplicationContext baglam;
    private RoomRepository odaDeposu;
    private JdbcTemplate veritabani;
    private TransactionTemplate islem;

    private TestUser sahip;
    private TestUser moderator;
    private TestUser uye;
    private TestUser disaridan;
    private Long oda;

    @BeforeEach
    void hazirla(ApplicationContext baglam) {
        this.baglam = baglam;
        odaDeposu = baglam.getBean(RoomRepository.class);
        veritabani = new JdbcTemplate(baglam.getBean(DataSource.class));
        islem = new TransactionTemplate(baglam.getBean(PlatformTransactionManager.class));
        sahip = users.create();
        moderator = users.create();
        uye = users.create();
        disaridan = users.create();
        oda = oda(RoomType.STUDY, RoomVisibility.PUBLIC);
    }

    @ParameterizedTest
    @ValueSource(strings = {"PUBLIC", "PRIVATE"})
    void nonMember_isForbiddenEverywhere(RoomVisibility gorunurluk) {
        Long hedefOda = oda(RoomType.STUDY, gorunurluk);
        Long oturum = olustur(sahip, hedefOda, "Oturum");

        for (TestUser yabanci : List.of(disaridan, users.admin())) {
            assertThat(send(GET, yabanci, YOL + "?roomId=" + hedefOda, null)).hasStatus(HttpStatus.FORBIDDEN);
            assertThat(send(GET, yabanci, yol(oturum), null)).hasStatus(HttpStatus.FORBIDDEN);
            assertThat(send(POST, yabanci, YOL, yeniGovde(hedefOda, "Yeni"))).hasStatus(HttpStatus.FORBIDDEN);
            assertThat(send(PUT, yabanci, yol(oturum), putGovde(null, "Yeni", "PLANNED")))
                    .hasStatus(HttpStatus.FORBIDDEN);
            assertThat(send(PATCH, yabanci, yol(oturum), "{\"title\": \"Yeni\"}")).hasStatus(HttpStatus.FORBIDDEN);
            assertThat(send(DELETE, yabanci, yol(oturum), null)).hasStatus(HttpStatus.FORBIDDEN);
        }
        assertThat(basliklar(sahip, "?roomId=" + hedefOda)).containsExactly("Oturum");
    }

    @Test
    void missingRoomOrSession_isNotFound() {
        for (TestUser kisi : List.of(sahip, disaridan, users.admin())) {
            assertThat(send(GET, kisi, YOL + "?roomId=" + OLMAYAN, null)).hasStatus(HttpStatus.NOT_FOUND);
            assertThat(send(POST, kisi, YOL, yeniGovde(OLMAYAN, "Yeni"))).hasStatus(HttpStatus.NOT_FOUND);
            assertThat(send(GET, kisi, yol(OLMAYAN), null)).hasStatus(HttpStatus.NOT_FOUND);
            assertThat(send(PUT, kisi, yol(OLMAYAN), putGovde(OLMAYAN, "Yeni", "FINISHED")))
                    .hasStatus(HttpStatus.NOT_FOUND);
            assertThat(send(PATCH, kisi, yol(OLMAYAN), "{\"id\": 1}")).hasStatus(HttpStatus.NOT_FOUND);
            assertThat(send(DELETE, kisi, yol(OLMAYAN), null)).hasStatus(HttpStatus.NOT_FOUND);
        }
    }

    @Test
    void member_onlyReads() {
        Long oturum = olustur(moderator, oda, "Oturum");

        assertThat(basliklar(uye, "?roomId=" + oda)).containsExactly("Oturum");
        MvcTestResult okunan = send(GET, uye, yol(oturum), null);
        assertThat(okunan).hasStatus(HttpStatus.OK);
        assertThat((Integer) read(okunan, "$.roomId")).isEqualTo(oda.intValue());

        assertThat(send(POST, uye, YOL, yeniGovde(oda, "Yeni"))).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(send(PUT, uye, yol(oturum), putGovde(null, "Yeni", "PLANNED"))).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(send(PATCH, uye, yol(oturum), "{\"status\": \"RUNNING\"}")).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(send(DELETE, uye, yol(oturum), null)).hasStatus(HttpStatus.FORBIDDEN);
        // Yetki, içerikten önce denetlenir: aynı istekler yetkiliye 400 dönerdi.
        assertThat(send(PUT, uye, yol(oturum), putGovde(OLMAYAN, "Yeni", "FINISHED")))
                .hasStatus(HttpStatus.FORBIDDEN);
        assertThat(send(PATCH, uye, yol(oturum), "{\"id\": 1}")).hasStatus(HttpStatus.FORBIDDEN);

        MvcTestResult degismeyen = send(GET, uye, yol(oturum), null);
        assertThat((String) read(degismeyen, "$.title")).isEqualTo("Oturum");
        assertThat((String) read(degismeyen, "$.status")).isEqualTo("PLANNED");
    }

    @Test
    void moderatorAndOwner_manageSessions() {
        for (TestUser yetkili : List.of(moderator, sahip)) {
            Long oturum = olustur(yetkili, oda, "Oturum");

            MvcTestResult baslayan = send(PATCH, yetkili, yol(oturum),
                    "{\"status\": \"RUNNING\", \"focusMinutes\": 40, \"breakMinutes\": 10, \"rounds\": 2}");
            assertThat(baslayan).hasStatus(HttpStatus.OK);
            assertThat((String) read(baslayan, "$.startedAt")).isNotBlank();
            assertThat((Boolean) read(baslayan, "$.timerActive")).isTrue();

            MvcTestResult biten = send(PUT, yetkili, yol(oturum), putGovde(null, "Biten", "FINISHED"));
            assertThat(biten).hasStatus(HttpStatus.OK);
            assertThat((String) read(biten, "$.title")).isEqualTo("Biten");
            assertThat((Integer) read(biten, "$.focusMinutes")).isEqualTo(40);
            assertThat((Boolean) read(biten, "$.timerActive")).isFalse();

            assertThat(send(PATCH, yetkili, yol(oturum), "{\"status\": \"RUNNING\"}"))
                    .hasStatus(HttpStatus.BAD_REQUEST);
            assertThat(send(DELETE, yetkili, yol(oturum), null)).hasStatus(HttpStatus.BAD_REQUEST);

            Long silinecek = olustur(yetkili, oda, "Silinecek");
            assertThat(send(DELETE, yetkili, yol(silinecek), null)).hasStatus(HttpStatus.NO_CONTENT);
            assertThat(send(GET, yetkili, yol(silinecek), null)).hasStatus(HttpStatus.NOT_FOUND);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"PUT", "PATCH"})
    void session_cannotMoveToAnotherRoom(HttpMethod metot) {
        Long digerOda = oda(RoomType.STUDY, RoomVisibility.PUBLIC);
        Long oturum = olustur(moderator, oda, "Oturum");

        for (Long hedef : List.of(digerOda, OLMAYAN)) {
            // Durum değişikliği de uygulanmamalı.
            MvcTestResult tasima = send(metot, moderator, yol(oturum), putGovde(hedef, "Taşınan", "RUNNING"));
            assertThat(tasima).hasStatus(HttpStatus.BAD_REQUEST);
            assertThat((String) read(tasima, "$.message")).isEqualTo("Oturum başka odaya taşınamaz");
        }
        MvcTestResult degismeyen = send(GET, moderator, yol(oturum), null);
        assertThat((String) read(degismeyen, "$.title")).isEqualTo("Oturum");
        assertThat((Integer) read(degismeyen, "$.roomId")).isEqualTo(oda.intValue());
        assertThat((Boolean) read(degismeyen, "$.timerActive")).isFalse();

        for (Long ayniOda : new Long[] {oda, null}) {
            assertThat(send(metot, moderator, yol(oturum), putGovde(ayniOda, "Yerinde", "PLANNED")))
                    .hasStatus(HttpStatus.OK);
        }
    }

    @Test
    void create_onlyInStudyRoom() {
        Long izlemeOdasi = oda(RoomType.WATCH, RoomVisibility.PUBLIC);

        assertThat(send(POST, moderator, YOL, yeniGovde(izlemeOdasi, "Yeni"))).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(send(POST, uye, YOL, yeniGovde(izlemeOdasi, "Yeni"))).hasStatus(HttpStatus.FORBIDDEN);
    }

    @Test
    void list_withoutRoomId_onlyMyRooms() {
        TestUser komsu = users.create();
        Long komsuOda = rooms.create(komsu, RoomType.STUDY, RoomVisibility.PUBLIC, 5);
        olustur(sahip, oda, "Benim");
        olustur(komsu, komsuOda, "Komşunun");

        assertThat(basliklar(uye, "")).containsExactly("Benim");
        assertThat(basliklar(komsu, "")).containsExactly("Komşunun");
        for (TestUser odasiz : List.of(disaridan, users.admin())) {
            MvcTestResult bos = send(GET, odasiz, YOL, null);
            assertThat((List<?>) read(bos, "$.content")).isEmpty();
            assertThat((Integer) read(bos, "$.totalElements")).isZero();
        }

        rooms.addMember(komsuOda, uye, RoomRole.MEMBER);
        assertThat(basliklar(uye, "")).containsExactly("Komşunun", "Benim");
        rooms.removeMember(oda, uye);
        assertThat(basliklar(uye, "")).containsExactly("Komşunun");
    }

    @Test
    void list_filtersSortsAndPages() {
        Long digerOda = oda(RoomType.STUDY, RoomVisibility.PRIVATE);
        olustur(sahip, oda, "b");
        Long baslayan = olustur(sahip, oda, "c");
        olustur(sahip, oda, "a");
        olustur(sahip, digerOda, "d");
        assertThat(send(PATCH, sahip, yol(baslayan), "{\"status\": \"RUNNING\"}")).hasStatus(HttpStatus.OK);

        assertThat(basliklar(uye, "")).containsExactly("d", "a", "c", "b");
        assertThat(basliklar(uye, "?sort=id,asc")).containsExactly("b", "c", "a", "d");
        assertThat(basliklar(uye, "?roomId=" + oda + "&sort=title,asc")).containsExactly("a", "b", "c");
        assertThat(basliklar(uye, "?status=RUNNING")).containsExactly("c");
        assertThat(basliklar(uye, "?roomId=" + oda + "&status=PLANNED")).containsExactly("a", "b");
        assertThat(basliklar(uye, "?roomId=" + digerOda + "&status=RUNNING")).isEmpty();

        MvcTestResult ikinciSayfa = send(GET, uye, YOL + "?roomId=" + oda + "&size=2&page=1", null);
        assertThat((List<String>) read(ikinciSayfa, "$.content[*].title")).containsExactly("b");
        assertThat((Integer) read(ikinciSayfa, "$.totalElements")).isEqualTo(3);
        assertThat((Integer) read(ikinciSayfa, "$.totalPages")).isEqualTo(2);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "sort=status,asc|Bu alana göre sıralanamaz; izin verilenler: id, title",
            "size=101|size 1 ile 100 arasında olmalı",
            "status=KRAL|status parametresi geçersiz"})
    void list_invalidParameter(String sorgu, String mesaj) {
        MvcTestResult sonuc = send(GET, uye, YOL + "?" + sorgu, null);

        assertThat(sonuc).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat((String) read(sonuc, "$.message")).isEqualTo(mesaj);
    }

    @Test
    void list_hasNoNPlusOne() {
        // Odalar farklı olmalı; aynı oda bir kez yüklenip N+1'i gizlerdi.
        for (int i = 0; i < 5; i++) {
            olustur(sahip, oda(RoomType.STUDY, RoomVisibility.PRIVATE), "Oturum " + i);
        }

        // Token sahibi, sayfa ve toplam: sayfa boyundan bağımsız üç sorgu.
        assertThat(listeninSorguSayisi(1)).isEqualTo(3);
        assertThat(listeninSorguSayisi(5)).isEqualTo(3);
    }

    @Test
    void onlyCreatingAndChangingStatus_areActivity() {
        Long oturum = olustur(moderator, oda, "Oturum");
        assertThat(rooms.lastActivity(oda)).isAfter(ESKI);

        rooms.setLastActivity(oda, ESKI);
        assertThat(send(PUT, moderator, yol(oturum), putGovde(oda, "Yeni", "PLANNED"))).hasStatus(HttpStatus.OK);
        assertThat(send(PATCH, moderator, yol(oturum), "{\"title\": \"Yine yeni\", \"rounds\": 3}"))
                .hasStatus(HttpStatus.OK);
        assertThat(rooms.lastActivity(oda)).isEqualTo(ESKI);

        assertThat(send(PATCH, moderator, yol(oturum), "{\"status\": \"RUNNING\"}")).hasStatus(HttpStatus.OK);
        assertThat(rooms.lastActivity(oda)).isAfter(ESKI);

        rooms.setLastActivity(oda, ESKI);
        assertThat(send(PATCH, moderator, yol(oturum), "{\"status\": \"FINISHED\"}")).hasStatus(HttpStatus.OK);
        assertThat(rooms.lastActivity(oda)).isAfter(ESKI);

        Long silinecek = olustur(moderator, oda, "Silinecek");
        rooms.setLastActivity(oda, ESKI);
        assertThat(send(DELETE, moderator, yol(silinecek), null)).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(rooms.lastActivity(oda)).isEqualTo(ESKI);
    }

    /**
     * Oda id'si kilitten önce okunur; o okuma sonrakilerin anlık görüntüsünü dondurmamalı. Dondursaydı kilidi
     * beklerken moderatörlüğü alınan kişi hâlâ moderatör görünürdü.
     */
    @ParameterizedTest
    @ValueSource(strings = {"PUT", "PATCH", "DELETE"})
    void write_seesDemotionMadeWhileItWaitedForTheLock(HttpMethod metot) throws Exception {
        Long oturum = olustur(moderator, oda, "Oturum");

        CompletableFuture<MvcTestResult> bekleyen = RoomLock.whileRequestWaits(odaDeposu, islem, oda,
                () -> send(metot, moderator, yol(oturum), putGovde(null, "Yeni", "RUNNING")),
                () -> rooms.changeRole(oda, moderator, RoomRole.MEMBER));

        assertThat(bekleyen.get(30, TimeUnit.SECONDS)).hasStatus(HttpStatus.FORBIDDEN);
        MvcTestResult degismeyen = send(GET, sahip, yol(oturum), null);
        assertThat((String) read(degismeyen, "$.title")).isEqualTo("Oturum");
        assertThat((String) read(degismeyen, "$.status")).isEqualTo("PLANNED");
    }

    /** Oturumun kendisi de kilitten sonra okunur; bayat durumla bitmiş oturum yeniden başlardı. */
    @ParameterizedTest
    @ValueSource(strings = {"PUT", "PATCH"})
    void start_seesStatusWrittenWhileItWaitedForTheLock(HttpMethod metot) throws Exception {
        Long oturum = olustur(moderator, oda, "Oturum");

        CompletableFuture<MvcTestResult> bekleyen = RoomLock.whileRequestWaits(odaDeposu, islem, oda,
                () -> send(metot, moderator, yol(oturum), putGovde(null, "Yeni", "RUNNING")),
                () -> veritabani.update("UPDATE study_sessions SET status = 'FINISHED' WHERE id = ?", oturum));

        assertThat(bekleyen.get(30, TimeUnit.SECONDS)).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat((String) read(send(GET, sahip, yol(oturum), null), "$.status")).isEqualTo("FINISHED");
    }

    @Test
    void create_seesDemotionMadeWhileItWaitedForTheLock() throws Exception {
        CompletableFuture<MvcTestResult> bekleyen = RoomLock.whileRequestWaits(odaDeposu, islem, oda,
                () -> send(POST, moderator, YOL, yeniGovde(oda, "Yeni")),
                () -> rooms.changeRole(oda, moderator, RoomRole.MEMBER));

        assertThat(bekleyen.get(30, TimeUnit.SECONDS)).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(basliklar(sahip, "?roomId=" + oda)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"PUT", "PATCH", "DELETE"})
    void write_toRoomDeletedWhileItWaited_isNotFound(HttpMethod metot) throws Exception {
        Long oturum = olustur(moderator, oda, "Oturum");

        CompletableFuture<MvcTestResult> bekleyen = RoomLock.whileRequestWaits(odaDeposu, islem, oda,
                () -> send(metot, moderator, yol(oturum), putGovde(null, "Yeni", "RUNNING")),
                () -> baglam.getBean(RoomDeletionService.class).delete(oda));

        assertThat(bekleyen.get(30, TimeUnit.SECONDS)).hasStatus(HttpStatus.NOT_FOUND);
    }

    private long listeninSorguSayisi(int sayfaBoyu) {
        return QueryCount.during(baglam.getBean(EntityManagerFactory.class),
                () -> assertThat(basliklar(uye, "?size=" + sayfaBoyu)).hasSize(sayfaBoyu));
    }

    /** Sahibi, bir moderatörü ve bir üyesi olan, son etkinliği eski oda. */
    private Long oda(RoomType tur, RoomVisibility gorunurluk) {
        Long yeni = rooms.create("Çalışma Odası", sahip, tur, gorunurluk, 10, ESKI);
        rooms.addMember(yeni, moderator, RoomRole.MODERATOR);
        rooms.addMember(yeni, uye, RoomRole.MEMBER);
        return yeni;
    }

    private Long olustur(TestUser kisi, Long odaId, String baslik) {
        MvcTestResult sonuc = send(POST, kisi, YOL, yeniGovde(odaId, baslik));
        assertThat(sonuc).hasStatus(HttpStatus.CREATED);
        Integer id = read(sonuc, "$.id");
        return id.longValue();
    }

    private List<String> basliklar(TestUser kisi, String sorgu) {
        MvcTestResult liste = send(GET, kisi, YOL + sorgu, null);
        assertThat(liste).hasStatus(HttpStatus.OK);
        return read(liste, "$.content[*].title");
    }

    private static String yol(Long oturumId) {
        return YOL + "/" + oturumId;
    }

    private static String yeniGovde(Long odaId, String baslik) {
        return "{\"roomId\": " + odaId + ", \"title\": \"" + baslik + "\", \"rounds\": 4}";
    }

    /** PUT için eksiksiz gövde; PATCH de kabul eder. */
    private static String putGovde(Long odaId, String baslik, String durum) {
        return "{\"roomId\": " + odaId + ", \"title\": \"" + baslik + "\", \"focusMinutes\": 40, "
                + "\"breakMinutes\": 10, \"rounds\": 2, \"status\": \"" + durum + "\"}";
    }
}
