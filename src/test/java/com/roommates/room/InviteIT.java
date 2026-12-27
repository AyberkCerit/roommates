package com.roommates.room;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ApplicationContext;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.jayway.jsonpath.JsonPath;

import com.roommates.support.AbstractIT;
import com.roommates.support.CapturedLogs;
import com.roommates.support.RoomLock;
import com.roommates.support.TestUsers.TestUser;

@MockitoSpyBean(types = RoomRepository.class)
class InviteIT extends AbstractIT {
    private static final long OLMAYAN = 999_999_999L;
    private static final Instant ESKI = Instant.parse("2026-12-01T10:00:00Z");
    private static final String GECERSIZ = "Davet kodu geçersiz";

    private RoomRepository odaDeposu;
    private JdbcTemplate veritabani;
    private TransactionTemplate islem;

    private TestUser sahip;
    private TestUser moderator;
    private TestUser uye;
    private TestUser disaridan;

    @BeforeEach
    void hazirla(ApplicationContext baglam) {
        odaDeposu = baglam.getBean(RoomRepository.class);
        veritabani = new JdbcTemplate(baglam.getBean(DataSource.class));
        islem = new TransactionTemplate(baglam.getBean(PlatformTransactionManager.class));
        sahip = users.create();
        moderator = users.create();
        uye = users.create();
        disaridan = users.create();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "{}", "{\"expiresAt\": null}"})
    void create_withoutExpiry(String govde) {
        Long oda = ozelOda();

        MvcTestResult sonuc = olustur(moderator, oda, govde);

        assertThat(sonuc).hasStatus(HttpStatus.CREATED);
        Integer davetId = oku(sonuc, "$.id");
        assertThat(sonuc.getResponse().getHeader(HttpHeaders.LOCATION))
                .endsWith("/api/rooms/" + oda + "/invites/" + davetId);
        assertThat((String) oku(sonuc, "$.code")).matches("[A-Za-z0-9_-]{22}");
        assertThat((Object) oku(sonuc, "$.expiresAt")).isNull();
        assertThat((Boolean) oku(sonuc, "$.revoked")).isFalse();
        assertThat((String) oku(sonuc, "$.createdAt")).isNotBlank();
        assertThat(sonEtkinlik(oda)).isEqualTo(ESKI);
    }

    @Test
    void create_responseMatchesLaterReads() {
        Long oda = ozelOda();

        MvcTestResult sonuc = olustur(sahip, oda, "{\"expiresAt\": \"2099-01-01T10:00:00.123456789Z\"}");

        assertThat(sonuc).hasStatus(HttpStatus.CREATED);
        MvcTestResult liste = listele(sahip, oda, "");
        assertThat((String) oku(sonuc, "$.expiresAt")).isEqualTo("2099-01-01T10:00:00.123456Z");
        for (String alan : List.of("code", "expiresAt", "createdAt")) {
            assertThat((Object) oku(liste, "$.content[0]." + alan)).isEqualTo(oku(sonuc, "$." + alan));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"2020-01-01T00:00:00Z", "+10000-01-01T00:00:00Z", "yarin"})
    void create_unusableExpiry(String an) {
        Long oda = ozelOda();

        assertThat(olustur(sahip, oda, "{\"expiresAt\": \"" + an + "\"}")).hasStatus(HttpStatus.BAD_REQUEST);

        assertThat(davetSayisi(oda)).isZero();
    }

    @Test
    void publicRoom_cannotCreateButCanList() {
        Long oda = oda(RoomVisibility.PUBLIC, 5);

        assertThat(olustur(sahip, oda, "")).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(olustur(moderator, oda, "")).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(olustur(uye, oda, "")).hasStatus(HttpStatus.FORBIDDEN);

        assertThat(listele(sahip, oda, "")).hasStatus(HttpStatus.OK);
        assertThat(davetSayisi(oda)).isZero();
    }

    @Test
    void membersAndOutsiders_areForbidden() {
        Long oda = ozelOda();
        Long davet = davetId(olustur(sahip, oda, ""));

        for (TestUser yetkisiz : List.of(uye, disaridan, users.admin())) {
            assertThat(olustur(yetkisiz, oda, "")).hasStatus(HttpStatus.FORBIDDEN);
            // Yetki, içerikten önce denetlenir.
            assertThat(olustur(yetkisiz, oda, "{\"expiresAt\": \"2020-01-01T00:00:00Z\"}"))
                    .hasStatus(HttpStatus.FORBIDDEN);
            assertThat(listele(yetkisiz, oda, "")).hasStatus(HttpStatus.FORBIDDEN);
            assertThat(iptal(yetkisiz, oda, davet)).hasStatus(HttpStatus.FORBIDDEN);
            assertThat(iptal(yetkisiz, oda, OLMAYAN)).hasStatus(HttpStatus.FORBIDDEN);
        }

        assertThat(davetSayisi(oda)).isEqualTo(1);
        assertThat(iptalEdildi(davet)).isFalse();
    }

    @Test
    void missingRoom() {
        assertThat(olustur(sahip, OLMAYAN, "")).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(listele(sahip, OLMAYAN, "")).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(iptal(sahip, OLMAYAN, 1L)).hasStatus(HttpStatus.NOT_FOUND);
    }

    @Test
    void list_newestFirstAndPaged() {
        Long oda = ozelOda();
        Long ilk = davetId(olustur(sahip, oda, ""));
        Long ikinci = davetId(olustur(moderator, oda, ""));
        davetId(olustur(sahip, ozelOda(), ""));

        MvcTestResult hepsi = listele(moderator, oda, "");
        assertThat(hepsi).hasStatus(HttpStatus.OK);
        assertThat((List<Integer>) oku(hepsi, "$.content[*].id"))
                .containsExactly(ikinci.intValue(), ilk.intValue());
        assertThat((Integer) oku(hepsi, "$.totalElements")).isEqualTo(2);

        MvcTestResult ikinciSayfa = listele(sahip, oda, "?size=1&page=1");
        assertThat((List<Integer>) oku(ikinciSayfa, "$.content[*].id")).containsExactly(ilk.intValue());
        assertThat((Integer) oku(ikinciSayfa, "$.totalPages")).isEqualTo(2);
        assertThat(listele(sahip, oda, "?size=0")).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void revoke_keepsTheRecordAndIsIdempotent() {
        Long oda = ozelOda();
        Long davet = davetId(olustur(sahip, oda, ""));

        assertThat(iptal(moderator, oda, davet)).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(iptal(sahip, oda, davet)).hasStatus(HttpStatus.NO_CONTENT);

        assertThat((Boolean) oku(listele(sahip, oda, ""), "$.content[0].revoked")).isTrue();
        assertThat(sonEtkinlik(oda)).isEqualTo(ESKI);
    }

    @Test
    void revoke_inviteOfAnotherRoomIsNotFound() {
        Long oda = ozelOda();
        Long digerDavet = davetId(olustur(sahip, ozelOda(), ""));

        assertThat(iptal(sahip, oda, digerDavet)).hasStatus(HttpStatus.NOT_FOUND);
        assertThat(iptal(sahip, oda, OLMAYAN)).hasStatus(HttpStatus.NOT_FOUND);

        assertThat(iptalEdildi(digerDavet)).isFalse();
    }

    @Test
    void join_validCodeServesSeveralPeople() {
        Long oda = ozelOda();
        String kod = kod(olustur(sahip, oda, "{\"expiresAt\": \"" + Instant.now().plus(Duration.ofDays(1)) + "\"}"));

        assertThat(katil(disaridan, oda, kod)).hasStatus(HttpStatus.CREATED);
        assertThat(katil(users.create(), oda, kod)).hasStatus(HttpStatus.CREATED);
    }

    @Test
    void join_fullRoomWithValidCode() {
        Long oda = oda(RoomVisibility.PRIVATE, 3);
        String kod = kod(olustur(sahip, oda, ""));

        assertThat(katil(disaridan, oda, kod)).hasStatus(HttpStatus.CONFLICT);
    }

    /** Süresi geçmiş, iptal edilmiş, bilinmeyen ve başka odanın kodu aynı cevabı alır. */
    @Test
    void join_unusableCodesAreIndistinguishable() {
        Long oda = ozelOda();
        String suresiGecmis = kod(olustur(sahip, oda, ""));
        veritabani.update("UPDATE room_invites SET expires_at = ? WHERE code = ?",
                "2020-01-01 00:00:00", suresiGecmis);
        MvcTestResult iptalEdilecek = olustur(sahip, oda, "");
        assertThat(iptal(sahip, oda, davetId(iptalEdilecek))).hasStatus(HttpStatus.NO_CONTENT);
        String baskaOdanin = kod(olustur(sahip, ozelOda(), ""));
        String gecerli = kod(olustur(sahip, oda, ""));

        for (String kod : List.of(suresiGecmis, kod(iptalEdilecek), baskaOdanin, "AAAAAAAAAAAAAAAAAAAAAA",
                harfBuyuklugunuDegistir(gecerli), gecerli + " ", "ş".repeat(22), "")) {
            MvcTestResult sonuc = katil(disaridan, oda, kod);

            assertThat(sonuc).as("[%s]", kod).hasStatus(HttpStatus.BAD_REQUEST);
            assertThat((String) oku(sonuc, "$.message")).isEqualTo(GECERSIZ);
        }
        assertThat(katil(disaridan, oda, gecerli)).hasStatus(HttpStatus.CREATED);
    }

    /** Büyük/küçük harf ayrımı yalnız uygulamanın değil şemanın da kuralıdır. */
    @Test
    void codeColumn_isCaseSensitive() {
        Long oda = ozelOda();
        String kod = kod(olustur(sahip, oda, ""));

        assertThat(veritabani.queryForObject("SELECT COUNT(*) FROM room_invites WHERE code = ?",
                Integer.class, harfBuyuklugunuDegistir(kod))).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"PUT", "PATCH"})
    void makingRoomPublic_revokesOpenCodesForGood(String metot) {
        Long oda = ozelOda();
        String kod = kod(olustur(sahip, oda, ""));
        Long suresiGecmis = davetId(olustur(sahip, oda, ""));
        veritabani.update("UPDATE room_invites SET expires_at = ? WHERE id = ?", "2020-01-01 00:00:00", suresiGecmis);
        Long komsu = ozelOda();
        Long komsuDaveti = davetId(olustur(sahip, komsu, ""));

        // Özel kalan odanın kodları durur.
        assertThat(gorunurlukDegistir(metot, oda, "PRIVATE", 5)).hasStatus(HttpStatus.OK);
        assertThat(acikKodSayisi(oda)).isEqualTo(2);

        assertThat(gorunurlukDegistir(metot, oda, "PUBLIC", 5)).hasStatus(HttpStatus.OK);
        assertThat(gorunurlukDegistir(metot, oda, "PRIVATE", 5)).hasStatus(HttpStatus.OK);

        assertThat(katil(disaridan, oda, kod)).hasStatus(HttpStatus.BAD_REQUEST);
        // Süresi dolmuş kod açık sayılmaz; kaydı olduğu gibi kalır.
        assertThat(iptalEdildi(suresiGecmis)).isFalse();
        assertThat(iptalEdildi(komsuDaveti)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"PUT", "PATCH"})
    void rejectedUpdate_keepsCodesOpen(String metot) {
        Long oda = ozelOda();
        olustur(sahip, oda, "");

        // Üç üyeli odada sınır 2 olamaz; görünürlük değişikliği de geri alınır.
        assertThat(gorunurlukDegistir(metot, oda, "PUBLIC", 2)).hasStatus(HttpStatus.BAD_REQUEST);

        assertThat(acikKodSayisi(oda)).isEqualTo(1);
    }

    @Test
    void deletingTheCreator_isNotBlocked() {
        Long oda = ozelOda();
        String kod = kod(olustur(moderator, oda, ""));

        assertThat(mvc.delete().uri("/api/users/" + moderator.id())
                .header(HttpHeaders.AUTHORIZATION, users.admin().bearer())).hasStatus(HttpStatus.NO_CONTENT);

        assertThat(veritabani.queryForObject("SELECT created_by_id FROM room_invites WHERE code = ?",
                Long.class, kod)).isNull();
    }

    @Test
    void removingAModerator_revokesTheirCodesOfThisRoomOnly() {
        Long oda = ozelOda();
        Long digerOda = ozelOda();
        String cikarilanin = kod(olustur(moderator, oda, ""));
        String sahibin = kod(olustur(sahip, oda, ""));
        String digerOdadaki = kod(olustur(moderator, digerOda, ""));

        assertThat(send(HttpMethod.DELETE, sahip, "/api/rooms/" + oda + "/members/" + moderator.id(), null))
                .hasStatus(HttpStatus.NO_CONTENT);

        assertThat(katil(users.create(), oda, cikarilanin)).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(katil(users.create(), oda, sahibin)).hasStatus(HttpStatus.CREATED);
        assertThat(katil(users.create(), digerOda, digerOdadaki)).hasStatus(HttpStatus.CREATED);
    }

    @Test
    void leavingOrLosingTheRole_keepsTheCodes() {
        Long oda = ozelOda();
        String kod = kod(olustur(moderator, oda, ""));
        String uyeYolu = "/api/rooms/" + oda + "/members/" + moderator.id();

        assertThat(send(HttpMethod.PATCH, sahip, uyeYolu, "{\"role\": \"MEMBER\"}")).hasStatus(HttpStatus.OK);
        assertThat(katil(users.create(), oda, kod)).hasStatus(HttpStatus.CREATED);
        assertThat(send(HttpMethod.DELETE, moderator, uyeYolu, null)).hasStatus(HttpStatus.NO_CONTENT);
        assertThat(katil(users.create(), oda, kod)).hasStatus(HttpStatus.CREATED);
    }

    /** Engel koddan önce denetlenir: cevap kodun geçerli olup olmadığını söylemez. */
    @Test
    void join_bannedUserWithValidCode() {
        Long oda = ozelOda();
        String kod = kod(olustur(sahip, oda, ""));
        assertThat(mvc.delete().uri("/api/rooms/" + oda + "/members/" + uye.id())
                .header(HttpHeaders.AUTHORIZATION, sahip.bearer())).hasStatus(HttpStatus.NO_CONTENT);

        MvcTestResult gecerliKodla = katil(uye, oda, kod);
        MvcTestResult bilinmeyenKodla = katil(uye, oda, "AAAAAAAAAAAAAAAAAAAAAA");

        assertThat(gecerliKodla).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(bilinmeyenKodla).hasStatus(HttpStatus.FORBIDDEN);
        assertThat((String) oku(gecerliKodla, "$.message")).isEqualTo(oku(bilinmeyenKodla, "$.message"));
    }

    /** Görünürlük kilitten sonra okunmalı: kilidi beklerken açılan odaya kod üretilemez. */
    @Test
    void create_seesVisibilityChangedWhileItWaitedForTheLock() throws Exception {
        Long oda = ozelOda();

        CompletableFuture<MvcTestResult> istek = RoomLock.whileRequestWaits(odaDeposu, islem, oda,
                () -> olustur(sahip, oda, ""),
                () -> veritabani.update("UPDATE rooms SET visibility = 'PUBLIC' WHERE id = ?", oda));

        assertThat(istek.get(30, TimeUnit.SECONDS)).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(davetSayisi(oda)).isZero();
    }

    @Test
    void revoke_seesDemotionMadeWhileItWaitedForTheLock() throws Exception {
        Long oda = ozelOda();
        Long davet = davetId(olustur(sahip, oda, ""));

        CompletableFuture<MvcTestResult> istek = RoomLock.whileRequestWaits(odaDeposu, islem, oda,
                () -> iptal(moderator, oda, davet),
                () -> veritabani.update("UPDATE room_memberships SET role = 'MEMBER' "
                        + "WHERE room_id = ? AND user_id = ?", oda, moderator.id()));

        assertThat(istek.get(30, TimeUnit.SECONDS)).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(iptalEdildi(davet)).isFalse();
    }

    @Test
    void join_seesRevocationMadeWhileItWaitedForTheLock() throws Exception {
        Long oda = ozelOda();
        String kod = kod(olustur(sahip, oda, ""));

        CompletableFuture<MvcTestResult> istek = RoomLock.whileRequestWaits(odaDeposu, islem, oda,
                () -> katil(disaridan, oda, kod),
                () -> veritabani.update("UPDATE room_invites SET revoked = 1 WHERE room_id = ?", oda));

        assertThat(istek.get(30, TimeUnit.SECONDS)).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void code_neverLogged(CapturedOutput cikti) {
        Long oda = ozelOda();
        List<String> kayitlar;
        String kod;

        // Spring ayrıntılı düzeylerde istek ve cevap gövdelerini de yazar.
        try (CapturedLogs bizim = new CapturedLogs("com.roommates");
             CapturedLogs springin = new CapturedLogs("org.springframework")) {
            kod = kod(olustur(sahip, oda, ""));
            assertThat(listele(sahip, oda, "")).hasStatus(HttpStatus.OK);
            assertThat(katil(disaridan, oda, kod)).hasStatus(HttpStatus.CREATED);
            // Reddedilen kod da günlüğe yazılmamalı.
            assertThat(katil(users.create(), ozelOda(), kod)).hasStatus(HttpStatus.BAD_REQUEST);
            assertThat(springin.messages())
                    .anyMatch(kayit -> kayit.contains("InviteResponse"))
                    .anyMatch(kayit -> kayit.contains("PageResponse"))
                    .anyMatch(kayit -> kayit.contains("JoinRequest"));
            kayitlar = List.of(bizim.messages().toString(), springin.messages().toString(), cikti.getAll());
        }

        assertThat(kayitlar).allSatisfy(metin -> assertThat(metin).doesNotContain(kod));
    }

    private Long ozelOda() {
        return oda(RoomVisibility.PRIVATE, 5);
    }

    /** Sahibi, bir moderatörü ve bir üyesi olan, son etkinliği eski oda. */
    private Long oda(RoomVisibility gorunurluk, int enFazlaUye) {
        Long oda = rooms.create("Davet Odası", sahip, RoomType.WATCH, gorunurluk, enFazlaUye, ESKI);
        rooms.addMember(oda, moderator, RoomRole.MODERATOR);
        rooms.addMember(oda, uye, RoomRole.MEMBER);
        return oda;
    }

    private MvcTestResult olustur(TestUser kisi, Long odaId, String govde) {
        var istek = mvc.post().uri("/api/rooms/" + odaId + "/invites")
                .header(HttpHeaders.AUTHORIZATION, kisi.bearer());
        if (!govde.isEmpty()) {
            istek.contentType(MediaType.APPLICATION_JSON).content(govde);
        }
        return istek.exchange();
    }

    private MvcTestResult listele(TestUser kisi, Long odaId, String sorgu) {
        return mvc.get().uri("/api/rooms/" + odaId + "/invites" + sorgu)
                .header(HttpHeaders.AUTHORIZATION, kisi.bearer()).exchange();
    }

    private MvcTestResult iptal(TestUser kisi, Long odaId, Long davetId) {
        return mvc.delete().uri("/api/rooms/" + odaId + "/invites/" + davetId)
                .header(HttpHeaders.AUTHORIZATION, kisi.bearer()).exchange();
    }

    private MvcTestResult katil(TestUser kisi, Long odaId, String kod) {
        return mvc.post().uri("/api/rooms/" + odaId + "/members")
                .header(HttpHeaders.AUTHORIZATION, kisi.bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"inviteCode\": \"" + kod + "\"}")
                .exchange();
    }

    private MvcTestResult gorunurlukDegistir(String metot, Long odaId, String gorunurluk, int enFazlaUye) {
        return mvc.method(HttpMethod.valueOf(metot)).uri("/api/rooms/" + odaId)
                .header(HttpHeaders.AUTHORIZATION, sahip.bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\": \"Davet Odası\", \"visibility\": \"" + gorunurluk
                        + "\", \"maxMembers\": " + enFazlaUye + "}")
                .exchange();
    }

    private Instant sonEtkinlik(Long odaId) {
        MvcTestResult oda = mvc.get().uri("/api/rooms/" + odaId)
                .header(HttpHeaders.AUTHORIZATION, sahip.bearer()).exchange();
        return Instant.parse(oku(oda, "$.lastActivityAt"));
    }

    private int davetSayisi(Long odaId) {
        return veritabani.queryForObject("SELECT COUNT(*) FROM room_invites WHERE room_id = ?",
                Integer.class, odaId);
    }

    private int acikKodSayisi(Long odaId) {
        return veritabani.queryForObject("SELECT COUNT(*) FROM room_invites WHERE room_id = ? AND revoked = 0",
                Integer.class, odaId);
    }

    private boolean iptalEdildi(Long davetId) {
        return veritabani.queryForObject("SELECT revoked FROM room_invites WHERE id = ?", Boolean.class, davetId);
    }

    private static String harfBuyuklugunuDegistir(String kod) {
        StringBuilder sonuc = new StringBuilder();
        for (char harf : kod.toCharArray()) {
            if (Character.isUpperCase(harf)) {
                sonuc.append(Character.toLowerCase(harf));
            } else {
                sonuc.append(Character.toUpperCase(harf));
            }
        }
        return sonuc.toString();
    }

    private static Long davetId(MvcTestResult sonuc) {
        assertThat(sonuc).hasStatus(HttpStatus.CREATED);
        Integer id = oku(sonuc, "$.id");
        return id.longValue();
    }

    private static String kod(MvcTestResult sonuc) {
        assertThat(sonuc).hasStatus(HttpStatus.CREATED);
        return oku(sonuc, "$.code");
    }

    private static <T> T oku(MvcTestResult sonuc, String yol) {
        return JsonPath.read(new String(sonuc.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8), yol);
    }
}
