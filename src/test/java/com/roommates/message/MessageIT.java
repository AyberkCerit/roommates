package com.roommates.message;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.HttpMethod.DELETE;
import static org.springframework.http.HttpMethod.GET;
import static org.springframework.http.HttpMethod.PATCH;
import static org.springframework.http.HttpMethod.POST;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.BrokenBarrierException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import javax.sql.DataSource;

import jakarta.persistence.EntityManagerFactory;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.ApplicationContext;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.roommates.room.RoomRepository;
import com.roommates.room.RoomRole;
import com.roommates.room.RoomType;
import com.roommates.room.RoomVisibility;
import com.roommates.support.AbstractIT;
import com.roommates.support.CapturedLogs;
import com.roommates.support.QueryCount;
import com.roommates.support.RoomLock;
import com.roommates.support.TestUsers.TestUser;

@MockitoSpyBean(types = RoomRepository.class)
class MessageIT extends AbstractIT {
    private static final long OLMAYAN = 999_999_999L;
    private static final Instant ESKI = Instant.parse("2026-12-01T10:00:00Z");

    private RoomRepository odaDeposu;
    private EntityManagerFactory fabrika;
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
        odaDeposu = baglam.getBean(RoomRepository.class);
        fabrika = baglam.getBean(EntityManagerFactory.class);
        veritabani = new JdbcTemplate(baglam.getBean(DataSource.class));
        islem = new TransactionTemplate(baglam.getBean(PlatformTransactionManager.class));
        sahip = users.create();
        moderator = users.create();
        uye = users.create();
        ikinciUye = users.create();
        disaridan = users.create();
        oda = oda(RoomVisibility.PUBLIC);
    }

    @Test
    void post_createsTheMessageAndCountsAsActivity() {
        MvcTestResult yeni = send(POST, uye, yol(oda), govde("Merhaba"));

        assertThat(yeni).hasStatus(HttpStatus.CREATED);
        Long mesaj = id(yeni);
        assertThat(yeni.getResponse().getHeader(HttpHeaders.LOCATION)).endsWith(yol(oda, mesaj));
        assertThat(yeni).bodyJson().extractingPath("$.authorId").isEqualTo(uye.id().intValue());
        assertThat(yeni).bodyJson().extractingPath("$.authorName").isEqualTo(uye.username());
        assertThat(yeni).bodyJson().extractingPath("$.content").isEqualTo("Merhaba");
        assertThat(yeni).bodyJson().extractingPath("$.editedAt").isNull();
        assertThat(rooms.lastActivity(oda)).isAfter(ESKI);

        MvcTestResult okunan = send(GET, ikinciUye, yol(oda, mesaj), null);
        assertThat(okunan).hasStatus(HttpStatus.OK);
        assertThat((String) read(okunan, "$.sentAt")).isEqualTo(read(yeni, "$.sentAt"));
        assertThat(okunan).bodyJson().extractingPath("$.content").isEqualTo("Merhaba");
    }

    @Test
    void content_isStoredExactlyAsSent() {
        String metin = "  Çğıİöşü şimdi 🎉👩‍💻\nikinci satır  ";

        Long mesaj = id(send(POST, uye, yol(oda), govde(metin.replace("\n", "\\n"))));

        assertThat((String) read(send(GET, uye, yol(oda, mesaj), null), "$.content")).isEqualTo(metin);
        assertThat((String) read(send(GET, uye, yol(oda), null), "$.content[0].content")).isEqualTo(metin);
    }

    /** POST ile PATCH aynı kuralları taşır. */
    @ParameterizedTest
    @ValueSource(strings = {"POST", "PATCH"})
    void content_limits(String metot) {
        Long mesaj = yaz(uye, oda, "İlk hali");
        String hedef = metot.equals("POST") ? yol(oda) : yol(oda, mesaj);
        var istek = HttpMethod.valueOf(metot);

        for (String govde : List.of(govde(""), govde("   "), govde("\\t\\n"), govde("a".repeat(1001)),
                "{}", "{\"content\": null}")) {
            MvcTestResult red = send(istek, uye, hedef, govde);
            assertThat(red).as(govde).hasStatus(HttpStatus.BAD_REQUEST);
            assertThat(red).bodyJson().extractingPath("$.fieldErrors[*].field").asArray().containsOnly("content");
        }
        assertThat(basliklar(oda)).containsExactly("İlk hali");

        assertThat(send(istek, uye, hedef, govde("a".repeat(1000))).getResponse().getStatus())
                .isEqualTo(metot.equals("POST") ? 201 : 200);
        // Sınır @Size gibi UTF-16 birimiyle sayılır: 500 emoji sığar.
        assertThat(send(istek, uye, hedef, govde("🎉".repeat(500))).getResponse().getStatus())
                .isEqualTo(metot.equals("POST") ? 201 : 200);
    }

    @ParameterizedTest
    @ValueSource(strings = {"PUBLIC", "PRIVATE"})
    void nonMember_isForbiddenEverywhere(RoomVisibility gorunurluk) {
        Long hedefOda = oda(gorunurluk);
        Long mesaj = yaz(uye, hedefOda, "Üyenin mesajı");

        for (TestUser yabanci : List.of(disaridan, users.admin())) {
            assertThat(send(GET, yabanci, yol(hedefOda), null)).hasStatus(HttpStatus.FORBIDDEN);
            assertThat(send(GET, yabanci, yol(hedefOda, mesaj), null)).hasStatus(HttpStatus.FORBIDDEN);
            assertThat(send(GET, yabanci, yol(hedefOda, OLMAYAN), null)).hasStatus(HttpStatus.FORBIDDEN);
            assertThat(send(POST, yabanci, yol(hedefOda), govde("Yeni"))).hasStatus(HttpStatus.FORBIDDEN);
            assertThat(send(PATCH, yabanci, yol(hedefOda, mesaj), govde("Yeni"))).hasStatus(HttpStatus.FORBIDDEN);
            assertThat(send(DELETE, yabanci, yol(hedefOda, mesaj), null)).hasStatus(HttpStatus.FORBIDDEN);
        }
        assertThat(basliklar(hedefOda)).containsExactly("Üyenin mesajı");
    }

    @Test
    void formerMember_cannotTouchOwnMessages() {
        Long mesaj = yaz(uye, oda, "Ayrılmadan");
        rooms.removeMember(oda, uye);

        assertThat(send(PATCH, uye, yol(oda, mesaj), govde("Sonradan"))).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(send(DELETE, uye, yol(oda, mesaj), null)).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(basliklar(oda)).containsExactly("Ayrılmadan");
    }

    @Test
    void edit_onlyByTheAuthor() {
        Long mesaj = yaz(uye, oda, "İlk");
        rooms.setLastActivity(oda, ESKI);

        for (TestUser baskasi : List.of(ikinciUye, moderator, sahip)) {
            assertThat(send(PATCH, baskasi, yol(oda, mesaj), govde("Değişti"))).hasStatus(HttpStatus.FORBIDDEN);
        }
        assertThat(rooms.lastActivity(oda)).isEqualTo(ESKI);

        MvcTestResult duzenlenen = send(PATCH, uye, yol(oda, mesaj), govde("Düzeltildi"));
        assertThat(duzenlenen).hasStatus(HttpStatus.OK);
        assertThat(duzenlenen).bodyJson().extractingPath("$.content").isEqualTo("Düzeltildi");
        String duzenlenme = read(duzenlenen, "$.editedAt");
        assertThat(Instant.parse(duzenlenme)).isAfter(Instant.parse((String) read(duzenlenen, "$.sentAt")));
        assertThat(rooms.lastActivity(oda)).isEqualTo(Instant.parse(duzenlenme));
        assertThat((String) read(send(GET, sahip, yol(oda, mesaj), null), "$.editedAt")).isEqualTo(duzenlenme);
    }

    @Test
    void patch_withId_isRefused() {
        Long mesaj = yaz(uye, oda, "İlk");

        MvcTestResult sonuc = send(PATCH, uye, yol(oda, mesaj), "{\"id\": " + mesaj + ", \"content\": \"Yeni\"}");

        assertThat(sonuc).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(basliklar(oda)).containsExactly("İlk");
    }

    @Test
    void delete_byAuthorModeratorAndOwnerOnly() {
        Long birinci = yaz(uye, oda, "1");
        Long ikinci = yaz(uye, oda, "2");
        Long ucuncu = yaz(uye, oda, "3");
        rooms.setLastActivity(oda, ESKI);

        assertThat(send(DELETE, ikinciUye, yol(oda, birinci), null)).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(send(DELETE, uye, yol(oda, birinci), null)).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(send(DELETE, moderator, yol(oda, ikinci), null)).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(send(DELETE, sahip, yol(oda, ucuncu), null)).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(send(GET, uye, yol(oda, birinci), null)).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(basliklar(oda)).isEmpty();
        assertThat(rooms.lastActivity(oda)).isEqualTo(ESKI);
    }

    @Test
    void missingRoomOrMessage_andTheOrderOfChecks() {
        Long digerOda = oda(RoomVisibility.PUBLIC);
        Long digerOdaninMesaji = yaz(uye, digerOda, "Başka odada");

        for (Long mesaj : List.of(OLMAYAN, digerOdaninMesaji)) {
            assertThat(send(GET, uye, yol(oda, mesaj), null)).hasStatus(HttpStatus.NOT_FOUND);
            assertThat(send(PATCH, uye, yol(oda, mesaj), govde("Yeni"))).hasStatus(HttpStatus.NOT_FOUND);
            assertThat(send(DELETE, sahip, yol(oda, mesaj), null)).hasStatus(HttpStatus.NOT_FOUND);
        }
        assertThat(basliklar(digerOda)).containsExactly("Başka odada");

        assertThat(send(GET, disaridan, yol(OLMAYAN), null)).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(send(POST, disaridan, yol(OLMAYAN), govde("Yeni"))).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(send(DELETE, disaridan, yol(OLMAYAN, digerOdaninMesaji), null)).hasStatus(HttpStatus.NOT_FOUND);
        // Bozuk gövde, odanın yokluğundan önce gelir; girişsiz istek hepsinden önce.
        assertThat(send(POST, disaridan, yol(OLMAYAN), govde(""))).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(mvc.get().uri(yol(OLMAYAN))).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void list_newestFirstAndPaged() {
        Long birinci = yaz(uye, oda, "1");
        Long ikinci = yaz(sahip, oda, "2");
        Long ucuncu = yaz(uye, oda, "3");
        an(birinci, "2026-12-02 10:00:00");
        an(ikinci, "2026-12-03 10:00:00");
        an(ucuncu, "2026-12-02 10:00:00");

        // Aynı anda gönderilenlerde büyük numara önce gelir.
        assertThat(basliklar(oda)).containsExactly("2", "3", "1");

        MvcTestResult sayfa = send(GET, uye, yol(oda) + "?page=1&size=2", null);
        assertThat(sayfa).hasStatus(HttpStatus.OK);
        assertThat((List<String>) read(sayfa, "$.content[*].content")).containsExactly("1");
        assertThat((Integer) read(sayfa, "$.totalElements")).isEqualTo(3);
        assertThat((Integer) read(sayfa, "$.totalPages")).isEqualTo(2);
        assertThat((Integer) read(send(GET, uye, yol(oda), null), "$.size")).isEqualTo(20);
        assertThat(send(GET, uye, yol(oda) + "?size=100", null)).hasStatus(HttpStatus.OK);
        assertThat(send(GET, uye, yol(oda) + "?size=101", null)).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(send(GET, uye, yol(oda) + "?page=-1", null)).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void list_doesNotQueryPerAuthor() {
        yaz(uye, oda, "1");
        long tekYazar = sorguSayisi();
        yaz(sahip, oda, "2");
        yaz(moderator, oda, "3");
        yaz(ikinciUye, oda, "4");

        assertThat(sorguSayisi()).isEqualTo(tekYazar);
    }

    @Test
    void deletedAuthor_leavesTheMessageBehind() {
        Long mesaj = yaz(uye, oda, "Kalıcı");

        assertThat(send(DELETE, users.admin(), "/api/users/" + uye.id(), null)).hasStatus(HttpStatus.NO_CONTENT);

        MvcTestResult okunan = send(GET, sahip, yol(oda, mesaj), null);
        assertThat(okunan).bodyJson().extractingPath("$.authorId").isNull();
        assertThat(okunan).bodyJson().extractingPath("$.authorName").isEqualTo("Silinmiş kullanıcı");
        assertThat((String) read(send(GET, sahip, yol(oda), null), "$.content[0].authorName"))
                .isEqualTo("Silinmiş kullanıcı");
        assertThat(send(PATCH, sahip, yol(oda, mesaj), govde("Yeni"))).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(send(DELETE, ikinciUye, yol(oda, mesaj), null)).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(send(DELETE, moderator, yol(oda, mesaj), null)).hasStatus(HttpStatus.NO_CONTENT);
    }

    /** Hesap silme ile oda silme aynı satırlara dokunur; deadlock olursa 409'dur, 500 değil. */
    @Test
    void deletingAuthorAndRoomAtOnce_neverFailsWith500() {
        TestUser yonetici = users.admin();
        // Silinen hesabın son isteği 409 alır ve uyarı yazar; beklenen satırlar konsola dökülmez.
        try (CapturedLogs _ = new CapturedLogs("com.roommates.common.error")) {
            for (int tur = 0; tur < 15; tur++) {
                Long hedefOda = oda(RoomVisibility.PUBLIC);
                TestUser yazar = users.create();
                rooms.addMember(hedefOda, yazar, RoomRole.MEMBER);
                for (int i = 0; i < 5; i++) {
                    yaz(yazar, hedefOda, "Mesaj " + i);
                }
                CyclicBarrier kapi = new CyclicBarrier(3);
                var odaSilme = CompletableFuture.supplyAsync(() -> {
                    bekle(kapi);
                    return send(DELETE, sahip, "/api/rooms/" + hedefOda, null).getResponse().getStatus();
                });
                var yazma = CompletableFuture.supplyAsync(() -> {
                    bekle(kapi);
                    return send(POST, yazar, yol(hedefOda), govde("Geç kalan")).getResponse().getStatus();
                });
                var hesapSilme = CompletableFuture.supplyAsync(() -> {
                    bekle(kapi);
                    return send(DELETE, yonetici, "/api/users/" + yazar.id(), null).getResponse().getStatus();
                });

                assertThat(odaSilme.join()).isIn(204, 409);
                assertThat(yazma.join()).isIn(201, 401, 403, 404, 409);
                assertThat(hesapSilme.join()).isIn(204, 409);
            }
        }
    }

    /** Rol kilitten sonra okunmalı: kilidi beklerken odadan çıkarılan artık yazamaz. */
    @Test
    void post_seesRemovalMadeWhileItWaitedForTheLock() throws Exception {
        CompletableFuture<MvcTestResult> istek = RoomLock.whileRequestWaits(odaDeposu, islem, oda,
                () -> send(POST, uye, yol(oda), govde("Geç kalan")),
                () -> rooms.removeMember(oda, uye));

        assertThat(istek.get(30, TimeUnit.SECONDS)).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(basliklar(oda)).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(strings = {"PATCH", "DELETE"})
    void change_seesRemovalMadeWhileItWaitedForTheLock(String metot) throws Exception {
        Long mesaj = yaz(uye, oda, "İlk");

        CompletableFuture<MvcTestResult> istek = RoomLock.whileRequestWaits(odaDeposu, islem, oda,
                () -> send(HttpMethod.valueOf(metot), uye, yol(oda, mesaj), govde("Yeni")),
                () -> rooms.removeMember(oda, uye));

        assertThat(istek.get(30, TimeUnit.SECONDS)).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(basliklar(oda)).containsExactly("İlk");
    }

    @Test
    void content_neverReachesTheLog() {
        String sir = "cok-gizli-mesaj-metni";
        try (CapturedLogs web = new CapturedLogs("org.springframework");
             CapturedLogs bizim = new CapturedLogs("com.roommates")) {
            Long mesaj = yaz(uye, oda, sir);
            send(PATCH, uye, yol(oda, mesaj), govde(sir + " düzeltildi"));
            send(GET, uye, yol(oda), null);
            send(GET, uye, yol(oda, mesaj), null);
            assertThat(send(POST, uye, yol(oda), govde(sir + "a".repeat(1000)))).hasStatus(HttpStatus.BAD_REQUEST);
            send(DELETE, uye, yol(oda, mesaj), null);

            List<String> satirlar = new ArrayList<>(web.messages());
            satirlar.addAll(bizim.messages());
            assertThat(satirlar.stream().filter(Objects::nonNull)).noneMatch(satir -> satir.contains(sir));
        }
    }

    private static void bekle(CyclicBarrier kapi) {
        try {
            kapi.await(10, TimeUnit.SECONDS);
        } catch (InterruptedException | BrokenBarrierException | TimeoutException hata) {
            throw new IllegalStateException(hata);
        }
    }

    private long sorguSayisi() {
        return QueryCount.during(fabrika, () -> assertThat(send(GET, uye, yol(oda), null)).hasStatus(HttpStatus.OK));
    }

    private void an(Long mesaj, String zaman) {
        veritabani.update("UPDATE messages SET sent_at = ? WHERE id = ?", zaman, mesaj);
    }

    /** Sahibi, moderatörü ve iki üyesi olan, son etkinliği eski oda. */
    private Long oda(RoomVisibility gorunurluk) {
        Long yeni = rooms.create("Sohbet Odası", sahip, RoomType.WATCH, gorunurluk, 6, ESKI);
        rooms.addMember(yeni, moderator, RoomRole.MODERATOR);
        rooms.addMember(yeni, uye, RoomRole.MEMBER);
        rooms.addMember(yeni, ikinciUye, RoomRole.MEMBER);
        return yeni;
    }

    private Long yaz(TestUser kisi, Long odaId, String metin) {
        MvcTestResult sonuc = send(POST, kisi, yol(odaId), govde(metin));
        assertThat(sonuc).hasStatus(HttpStatus.CREATED);
        return id(sonuc);
    }

    private List<String> basliklar(Long odaId) {
        return read(send(GET, sahip, yol(odaId) + "?size=100", null), "$.content[*].content");
    }

    private static String govde(String metin) {
        return "{\"content\": \"" + metin + "\"}";
    }

    private static String yol(Long odaId) {
        return "/api/rooms/" + odaId + "/messages";
    }

    private static String yol(Long odaId, Long mesajId) {
        return yol(odaId) + "/" + mesajId;
    }

    private static Long id(MvcTestResult sonuc) {
        Integer id = read(sonuc, "$.id");
        return id.longValue();
    }
}
