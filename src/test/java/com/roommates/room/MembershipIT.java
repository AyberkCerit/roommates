package com.roommates.room;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.ApplicationContext;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.jayway.jsonpath.JsonPath;

import com.roommates.support.AbstractIT;
import com.roommates.support.RoomLock;
import com.roommates.support.TestUsers.TestUser;

@MockitoSpyBean(types = {RoomRepository.class, RoomMembershipRepository.class})
class MembershipIT extends AbstractIT {
    private static final long OLMAYAN = 999_999_999L;
    private static final Instant ESKI = Instant.parse("2026-12-01T10:00:00Z");

    private RoomRepository odaDeposu;
    private RoomMembershipRepository uyelikDeposu;
    private JdbcTemplate veritabani;
    private TransactionTemplate islem;

    private TestUser sahip;
    private TestUser moderator;
    private TestUser uye;
    private TestUser disaridan;

    @BeforeEach
    void hazirla(ApplicationContext baglam) {
        odaDeposu = baglam.getBean(RoomRepository.class);
        uyelikDeposu = baglam.getBean(RoomMembershipRepository.class);
        veritabani = new JdbcTemplate(baglam.getBean(DataSource.class));
        islem = new TransactionTemplate(baglam.getBean(PlatformTransactionManager.class));
        sahip = users.create();
        moderator = users.create();
        uye = users.create();
        disaridan = users.create();
    }

    @Test
    void join_public() {
        Long oda = acikOda(5);

        MvcTestResult ilk = katil(disaridan, oda);
        assertThat(ilk).hasStatus(HttpStatus.CREATED);
        assertThat(ilk.getResponse().getHeader(HttpHeaders.LOCATION))
                .endsWith("/api/rooms/" + oda + "/members/" + disaridan.id());
        assertThat(ilk).bodyJson().extractingPath("$.userId").isEqualTo(disaridan.id().intValue());
        assertThat(ilk).bodyJson().extractingPath("$.username").isEqualTo(disaridan.username());
        assertThat(ilk).bodyJson().extractingPath("$.displayName").isEqualTo(disaridan.username());
        assertThat(ilk).bodyJson().extractingPath("$.role").isEqualTo("MEMBER");
        String katilma = oku(ilk, "$.joinedAt");
        assertThat(sonEtkinlik(oda)).isAfter(ESKI);

        etkinligiEskit(oda);
        MvcTestResult ikinci = katil(disaridan, oda);
        assertThat(ikinci).hasStatus(HttpStatus.OK);
        assertThat((String) oku(ikinci, "$.joinedAt")).isEqualTo(katilma);
        assertThat((String) oku(ikinci, "$.role")).isEqualTo("MEMBER");
        assertThat(uyeSayisi(oda)).isEqualTo(4);
        assertThat(sonEtkinlik(oda)).isEqualTo(ESKI);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "{}", "{\"inviteCode\": null}"})
    void join_bodyIsOptional(String govde) {
        assertThat(katil(disaridan, acikOda(5), govde)).hasStatus(HttpStatus.CREATED);
        assertThat(katil(disaridan, ozelOda(5), govde)).hasStatus(HttpStatus.FORBIDDEN);
    }

    @Test
    void join_codeSentToPublicRoomIsIgnored() {
        assertThat(katil(disaridan, acikOda(5), "{\"inviteCode\": \"yanlis\"}")).hasStatus(HttpStatus.CREATED);
    }

    @Test
    void join_full() {
        Long oda = acikOda(3);

        assertThat(katil(disaridan, oda)).hasStatus(HttpStatus.CONFLICT);

        assertThat(uyeSayisi(oda)).isEqualTo(3);
        assertThat(sonEtkinlik(oda)).isEqualTo(ESKI);
        // Dolu odada zaten üye olan reddedilmez.
        assertThat(katil(uye, oda)).hasStatus(HttpStatus.OK);
    }

    @Test
    void join_privateWithoutCode() {
        Long oda = ozelOda(5);

        assertThat(katil(disaridan, oda)).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(katil(users.admin(), oda)).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(katil(uye, oda)).hasStatus(HttpStatus.OK);
        assertThat(uyeSayisi(oda)).isEqualTo(3);
    }

    /** Kod, doluluktan önce denetlenir; geçerli kodlar {@link InviteIT}'te. */
    @Test
    void join_privateWithUnknownCode() {
        String govde = "{\"inviteCode\": \"ABC123\"}";

        assertThat(katil(disaridan, ozelOda(5), govde)).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(katil(disaridan, ozelOda(3), govde)).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void join_banned() {
        Long oda = acikOda(5);
        assertThat(cikar(sahip, oda, uye)).hasStatus(HttpStatus.NO_CONTENT);

        assertThat(katil(uye, oda)).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(uyeSayisi(oda)).isEqualTo(2);

        assertThat(engeliKaldir(moderator, oda, uye.id())).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(katil(uye, oda)).hasStatus(HttpStatus.CREATED);
    }

    @Test
    void join_bannedIsCheckedBeforeVisibilityAndCapacity() {
        for (Long oda : List.of(acikOda(3), ozelOda(3))) {
            assertThat(cikar(sahip, oda, uye)).hasStatus(HttpStatus.NO_CONTENT);
            rooms.addMember(oda, users.create(), RoomRole.MEMBER);

            MvcTestResult sonuc = katil(uye, oda, "{\"inviteCode\": \"ABC123\"}");

            assertThat(sonuc).hasStatus(HttpStatus.FORBIDDEN);
            assertThat((String) oku(sonuc, "$.message")).contains("çıkarıldınız");
        }
    }

    /**
     * Son boş yere iki kişi. Üye sayan iş parçacığı diğerinin de saymasını kısa süre bekler: kilit varsa
     * diğeri sayamadığı için süre dolar; kilit yoksa ikisi de aynı sayıyı görür ve test düşer.
     */
    @Test
    void join_lastSeatConcurrently_oneWins() throws Exception {
        Long oda = rooms.create(sahip, RoomType.WATCH, RoomVisibility.PUBLIC, 2);
        CountDownLatch sayanlar = new CountDownLatch(2);
        doAnswer(cagri -> {
            Object sayi = cagri.callRealMethod();
            sayanlar.countDown();
            sayanlar.await(2, TimeUnit.SECONDS);
            return sayi;
        }).when(uyelikDeposu).countByRoomId(anyLong());

        CompletableFuture<Integer> birinci = CompletableFuture.supplyAsync(
                () -> katil(uye, oda).getResponse().getStatus());
        CompletableFuture<Integer> ikinci = CompletableFuture.supplyAsync(
                () -> katil(disaridan, oda).getResponse().getStatus());

        assertThat(List.of(birinci.get(30, TimeUnit.SECONDS), ikinci.get(30, TimeUnit.SECONDS)))
                .containsExactlyInAnyOrder(201, 409);
        assertThat(uyeSayisi(oda)).isEqualTo(2);
    }

    @Test
    void leave_owner() {
        Long oda = acikOda(5);

        assertThat(cikar(sahip, oda, sahip)).hasStatus(HttpStatus.BAD_REQUEST);

        assertThat(uyeSayisi(oda)).isEqualTo(3);
    }

    @Test
    void leave_member() {
        Long oda = acikOda(5);

        assertThat(cikar(uye, oda, uye)).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(cikar(moderator, oda, moderator)).hasStatus(HttpStatus.NO_CONTENT);

        assertThat(uyeSayisi(oda)).isEqualTo(1);
        assertThat(sonEtkinlik(oda)).isEqualTo(ESKI);
        assertThat(engelSayisi(oda)).isZero();
        assertThat(cikar(uye, oda, uye)).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(katil(uye, oda)).hasStatus(HttpStatus.CREATED);
    }

    @Test
    void kick_matrix() {
        TestUser ikinciModerator = users.create();
        TestUser ikinciUye = users.create();
        Long oda = acikOda(10);
        rooms.addMember(oda, ikinciModerator, RoomRole.MODERATOR);
        rooms.addMember(oda, ikinciUye, RoomRole.MEMBER);

        assertThat(cikar(moderator, oda, ikinciModerator)).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(cikar(moderator, oda, sahip)).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(cikar(uye, oda, ikinciUye)).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(cikar(uye, oda, moderator)).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(cikar(uye, oda, sahip)).hasStatus(HttpStatus.FORBIDDEN);
        for (TestUser yabanci : List.of(disaridan, users.admin())) {
            assertThat(cikar(yabanci, oda, uye)).hasStatus(HttpStatus.FORBIDDEN);
            assertThat(cikar(yabanci, oda, sahip)).hasStatus(HttpStatus.FORBIDDEN);
        }
        assertThat(uyeSayisi(oda)).isEqualTo(5);
        assertThat(engelSayisi(oda)).isZero();

        assertThat(cikar(moderator, oda, ikinciUye)).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(cikar(sahip, oda, ikinciModerator)).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(cikar(sahip, oda, uye)).hasStatus(HttpStatus.NO_CONTENT);

        assertThat(uyeSayisi(oda)).isEqualTo(2);
        assertThat(engelSayisi(oda)).isEqualTo(3);
        assertThat(sonEtkinlik(oda)).isEqualTo(ESKI);
    }

    @Test
    void kick_missingRoomOrTarget() {
        Long oda = acikOda(5);

        assertThat(cikar(sahip, oda, disaridan)).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(cikar(moderator, oda, disaridan)).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(cikar(uye, oda, disaridan)).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(cikar(sahip, OLMAYAN, uye)).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(engelSayisi(oda)).isZero();
    }

    @Test
    void promote_andDemote() {
        Long oda = acikOda(5);

        MvcTestResult yukselen = rolDegistir(sahip, oda, uye.id(), "{\"role\": \"MODERATOR\"}");
        assertThat(yukselen).hasStatus(HttpStatus.OK);
        assertThat(yukselen).bodyJson().extractingPath("$.userId").isEqualTo(uye.id().intValue());
        assertThat(yukselen).bodyJson().extractingPath("$.role").isEqualTo("MODERATOR");
        assertThat(rol(oda, uye)).isEqualTo("MODERATOR");

        assertThat(rolDegistir(sahip, oda, uye.id(), "{\"role\": \"MODERATOR\"}")).hasStatus(HttpStatus.OK);
        assertThat(rol(oda, uye)).isEqualTo("MODERATOR");

        assertThat(rolDegistir(sahip, oda, uye.id(), "{\"role\": \"MEMBER\"}")).hasStatus(HttpStatus.OK);
        assertThat(rol(oda, uye)).isEqualTo("MEMBER");
        assertThat(sonEtkinlik(oda)).isEqualTo(ESKI);
    }

    @Test
    void promote_byModerator() {
        Long oda = acikOda(5);

        for (TestUser yetkisiz : List.of(moderator, uye, disaridan, users.admin())) {
            assertThat(rolDegistir(yetkisiz, oda, uye.id(), "{\"role\": \"MODERATOR\"}"))
                    .hasStatus(HttpStatus.FORBIDDEN);
            // Yetki, içerikten önce denetlenir.
            assertThat(rolDegistir(yetkisiz, oda, uye.id(), "{}")).hasStatus(HttpStatus.FORBIDDEN);
        }

        assertThat(rol(oda, uye)).isEqualTo("MEMBER");
    }

    @Test
    void promote_toOwner() {
        Long oda = acikOda(5);

        for (String govde : List.of("{\"role\": \"OWNER\"}", "{}", "{\"role\": null}", "{\"role\": \"KRAL\"}",
                "{\"id\": 1, \"role\": \"MODERATOR\"}")) {
            assertThat(rolDegistir(sahip, oda, uye.id(), govde)).as(govde).hasStatus(HttpStatus.BAD_REQUEST);
        }
        assertThat(rolDegistir(sahip, oda, sahip.id(), "{\"role\": \"MEMBER\"}"))
                .hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(rolDegistir(sahip, oda, disaridan.id(), "{\"role\": \"MEMBER\"}"))
                .hasStatus(HttpStatus.NOT_FOUND);
        assertThat(rolDegistir(sahip, OLMAYAN, uye.id(), "{\"role\": \"MEMBER\"}"))
                .hasStatus(HttpStatus.NOT_FOUND);

        assertThat(rol(oda, uye)).isEqualTo("MEMBER");
        assertThat(rol(oda, sahip)).isEqualTo("OWNER");
    }

    @Test
    void members_listedForMembersOnly() {
        Long oda = acikOda(5);

        for (TestUser gorebilen : List.of(sahip, moderator, uye)) {
            assertThat(uyeler(gorebilen, oda)).hasStatus(HttpStatus.OK);
        }
        assertThat(uyeler(disaridan, oda)).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(uyeler(users.admin(), oda)).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(uyeler(sahip, OLMAYAN)).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void members_sortedAndPaged() {
        Long oda = acikOda(5);
        List<String> katilmaSirasi = List.of(sahip.username(), moderator.username(), uye.username());
        List<String> adSirasi = katilmaSirasi.stream().sorted().toList();

        MvcTestResult hepsi = uyeler(uye, oda);
        assertThat(metinler(hepsi, "$.content[*].username")).isEqualTo(katilmaSirasi);
        assertThat(metinler(hepsi, "$.content[*].role")).containsExactly("OWNER", "MODERATOR", "MEMBER");
        assertThat((Integer) oku(hepsi, "$.totalElements")).isEqualTo(3);

        assertThat(metinler(uyeler(uye, oda, "?sort=username,asc"), "$.content[*].username"))
                .isEqualTo(adSirasi);
        assertThat(metinler(uyeler(uye, oda, "?sort=joinedAt,desc"), "$.content[*].username"))
                .isEqualTo(katilmaSirasi.reversed());

        MvcTestResult ikinciSayfa = uyeler(uye, oda, "?size=2&page=1");
        assertThat(metinler(ikinciSayfa, "$.content[*].username")).containsExactly(uye.username());
        assertThat((Integer) oku(ikinciSayfa, "$.totalPages")).isEqualTo(2);

        assertThat(uyeler(uye, oda, "?sort=role,asc")).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(uyeler(uye, oda, "?size=0")).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void bans_listedNewestFirst() {
        TestUser ikinciUye = users.create();
        Long oda = acikOda(5);
        rooms.addMember(oda, ikinciUye, RoomRole.MEMBER);
        assertThat(cikar(sahip, oda, uye)).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(cikar(sahip, oda, ikinciUye)).hasStatus(HttpStatus.NO_CONTENT);

        for (TestUser gorebilen : List.of(sahip, moderator)) {
            MvcTestResult liste = engeller(gorebilen, oda, "");
            assertThat(liste).hasStatus(HttpStatus.OK);
            assertThat(metinler(liste, "$.content[*].username"))
                    .containsExactly(ikinciUye.username(), uye.username());
            assertThat((Integer) oku(liste, "$.content[0].userId")).isEqualTo(ikinciUye.id().intValue());
            assertThat((String) oku(liste, "$.content[0].bannedAt")).isNotBlank();
            assertThat((Integer) oku(liste, "$.totalElements")).isEqualTo(2);
        }
        assertThat(metinler(engeller(sahip, oda, "?size=1&page=1"), "$.content[*].username"))
                .containsExactly(uye.username());
    }

    @Test
    void bans_onlyForOwnerAndModerator() {
        TestUser ikinciUye = users.create();
        Long oda = acikOda(5);
        rooms.addMember(oda, ikinciUye, RoomRole.MEMBER);
        assertThat(cikar(sahip, oda, ikinciUye)).hasStatus(HttpStatus.NO_CONTENT);

        for (TestUser yetkisiz : List.of(uye, disaridan, ikinciUye, users.admin())) {
            assertThat(engeller(yetkisiz, oda, "")).hasStatus(HttpStatus.FORBIDDEN);
            assertThat(engeliKaldir(yetkisiz, oda, ikinciUye.id())).hasStatus(HttpStatus.FORBIDDEN);
        }
        assertThat(engeller(sahip, OLMAYAN, "")).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(engeliKaldir(sahip, OLMAYAN, ikinciUye.id())).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(engeliKaldir(sahip, oda, uye.id())).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(engelSayisi(oda)).isEqualTo(1);

        assertThat(engeliKaldir(sahip, oda, ikinciUye.id())).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(engeliKaldir(sahip, oda, ikinciUye.id())).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(sonEtkinlik(oda)).isEqualTo(ESKI);
    }

    /** Rol kilitten sonra okunmalı: kilidi beklerken moderatörlüğü alınan kişi artık çıkaramaz. */
    @Test
    void kick_seesDemotionMadeWhileItWaitedForTheLock() throws Exception {
        Long oda = acikOda(5);

        CompletableFuture<MvcTestResult> istek = RoomLock.whileRequestWaits(odaDeposu, islem, oda,
                () -> cikar(moderator, oda, uye),
                () -> veritabani.update("UPDATE room_memberships SET role = 'MEMBER' "
                        + "WHERE room_id = ? AND user_id = ?", oda, moderator.id()));

        assertThat(istek.get(30, TimeUnit.SECONDS)).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(uyeSayisi(oda)).isEqualTo(3);
    }

    /** Hedef kilitten sonra okunmalı: kilidi beklerken odadan ayrılanın rolü değiştirilemez. */
    @Test
    void changeRole_seesLeaveMadeWhileItWaitedForTheLock() throws Exception {
        Long oda = acikOda(5);

        CompletableFuture<MvcTestResult> istek = RoomLock.whileRequestWaits(odaDeposu, islem, oda,
                () -> rolDegistir(sahip, oda, uye.id(), "{\"role\": \"MODERATOR\"}"),
                () -> rooms.removeMember(oda, uye));

        assertThat(istek.get(30, TimeUnit.SECONDS)).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(uyeSayisi(oda)).isEqualTo(2);
    }

    /** Rol kilitten sonra okunmalı: kilidi beklerken moderatörlüğü alınan kişi artık engel kaldıramaz. */
    @Test
    void unban_seesDemotionMadeWhileItWaitedForTheLock() throws Exception {
        Long oda = acikOda(5);
        assertThat(cikar(sahip, oda, uye)).hasStatus(HttpStatus.NO_CONTENT);

        CompletableFuture<MvcTestResult> istek = RoomLock.whileRequestWaits(odaDeposu, islem, oda,
                () -> engeliKaldir(moderator, oda, uye.id()),
                () -> veritabani.update("UPDATE room_memberships SET role = 'MEMBER' "
                        + "WHERE room_id = ? AND user_id = ?", oda, moderator.id()));

        assertThat(istek.get(30, TimeUnit.SECONDS)).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(engelSayisi(oda)).isEqualTo(1);
    }

    /** Sahibi, bir moderatörü ve bir üyesi olan, son etkinliği eski açık oda. */
    private Long acikOda(int enFazlaUye) {
        return oda(RoomVisibility.PUBLIC, enFazlaUye);
    }

    private Long ozelOda(int enFazlaUye) {
        return oda(RoomVisibility.PRIVATE, enFazlaUye);
    }

    private Long oda(RoomVisibility gorunurluk, int enFazlaUye) {
        Long oda = rooms.create("Üyelik Odası", sahip, RoomType.WATCH, gorunurluk, enFazlaUye, ESKI);
        rooms.addMember(oda, moderator, RoomRole.MODERATOR);
        rooms.addMember(oda, uye, RoomRole.MEMBER);
        return oda;
    }

    private int uyeSayisi(Long odaId) {
        return veritabani.queryForObject("SELECT COUNT(*) FROM room_memberships WHERE room_id = ?",
                Integer.class, odaId);
    }

    private int engelSayisi(Long odaId) {
        return veritabani.queryForObject("SELECT COUNT(*) FROM room_bans WHERE room_id = ?", Integer.class, odaId);
    }

    private String rol(Long odaId, TestUser kisi) {
        return veritabani.queryForObject("SELECT role FROM room_memberships WHERE room_id = ? AND user_id = ?",
                String.class, odaId, kisi.id());
    }

    private Instant sonEtkinlik(Long odaId) {
        MvcTestResult oda = mvc.get().uri("/api/rooms/" + odaId)
                .header(HttpHeaders.AUTHORIZATION, sahip.bearer()).exchange();
        return Instant.parse(oku(oda, "$.lastActivityAt"));
    }

    private void etkinligiEskit(Long odaId) {
        islem.executeWithoutResult(durum -> odaDeposu.findByIdForUpdate(odaId).orElseThrow().touch(ESKI));
    }

    private MvcTestResult katil(TestUser kisi, Long odaId) {
        return mvc.post().uri("/api/rooms/" + odaId + "/members")
                .header(HttpHeaders.AUTHORIZATION, kisi.bearer()).exchange();
    }

    private MvcTestResult katil(TestUser kisi, Long odaId, String govde) {
        return mvc.post().uri("/api/rooms/" + odaId + "/members")
                .header(HttpHeaders.AUTHORIZATION, kisi.bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .content(govde)
                .exchange();
    }

    private MvcTestResult uyeler(TestUser kisi, Long odaId) {
        return uyeler(kisi, odaId, "");
    }

    private MvcTestResult uyeler(TestUser kisi, Long odaId, String sorgu) {
        return mvc.get().uri("/api/rooms/" + odaId + "/members" + sorgu)
                .header(HttpHeaders.AUTHORIZATION, kisi.bearer()).exchange();
    }

    private MvcTestResult rolDegistir(TestUser kisi, Long odaId, Long hedefId, String govde) {
        return mvc.patch().uri("/api/rooms/" + odaId + "/members/" + hedefId)
                .header(HttpHeaders.AUTHORIZATION, kisi.bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .content(govde)
                .exchange();
    }

    private MvcTestResult cikar(TestUser kisi, Long odaId, TestUser hedef) {
        return mvc.delete().uri("/api/rooms/" + odaId + "/members/" + hedef.id())
                .header(HttpHeaders.AUTHORIZATION, kisi.bearer()).exchange();
    }

    private MvcTestResult engeller(TestUser kisi, Long odaId, String sorgu) {
        return mvc.get().uri("/api/rooms/" + odaId + "/bans" + sorgu)
                .header(HttpHeaders.AUTHORIZATION, kisi.bearer()).exchange();
    }

    private MvcTestResult engeliKaldir(TestUser kisi, Long odaId, Long hedefId) {
        return mvc.delete().uri("/api/rooms/" + odaId + "/bans/" + hedefId)
                .header(HttpHeaders.AUTHORIZATION, kisi.bearer()).exchange();
    }

    private static List<String> metinler(MvcTestResult sonuc, String yol) {
        return oku(sonuc, yol);
    }

    private static <T> T oku(MvcTestResult sonuc, String yol) {
        return JsonPath.read(new String(sonuc.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8), yol);
    }
}
