package com.roommates.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doAnswer;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ApplicationContext;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.jayway.jsonpath.JsonPath;

import com.roommates.support.AbstractIT;
import com.roommates.support.CapturedLogs;
import com.roommates.support.TestUsers;
import com.roommates.support.TestUsers.TestUser;
import com.roommates.user.User;
import com.roommates.user.UserRepository;

@MockitoSpyBean(types = UserRepository.class)
class AccountIT extends AbstractIT {
    private static final String PAROLA = "Kayit.2026!";

    private ApplicationContext baglam;

    @BeforeEach
    void hazirla(ApplicationContext baglam) {
        this.baglam = baglam;
    }

    @Test
    void register_thenLogin() {
        String ad = yeniAd();

        MvcTestResult kayit = kaydol(ad, ad + "@example.com", PAROLA);

        assertThat(kayit).hasStatus(HttpStatus.CREATED).hasHeader(HttpHeaders.LOCATION, "/api/me");
        assertThat(kayit).bodyJson().extractingPath("$.id").isNotNull();
        assertThat(kayit).bodyJson().extractingPath("$.username").isEqualTo(ad);
        assertThat(kayit).bodyJson().extractingPath("$.email").isEqualTo(ad + "@example.com");
        assertThat(kayit).bodyJson().extractingPath("$.displayName").isEqualTo("Yeni Üye");
        assertThat(kayit).bodyJson().extractingPath("$.createdAt").isNotNull();
        assertThat(kayit).bodyJson().doesNotHavePath("$.password");

        MvcTestResult giris = girisYap(ad, PAROLA);
        assertThat(giris).hasStatus(HttpStatus.OK);
        MvcTestResult ben = benGetir("Bearer " + alan(giris, "$.accessToken"));
        assertThat(ben).hasStatus(HttpStatus.OK);
        assertThat(ben).bodyJson().extractingPath("$.username").isEqualTo(ad);
    }

    @Test
    void register_ignoresRolesEnabledAndId() {
        String ad = yeniAd();
        TestUser baskasi = users.create();

        MvcTestResult kayit = gonder("/api/auth/register", """
                {"username": "%s", "email": "%s@example.com", "displayName": "Yeni Üye", "password": "%s",
                 "roles": ["ROLE_ADMIN"], "enabled": false, "id": %d}
                """.formatted(ad, ad, PAROLA, baskasi.id()));

        assertThat(kayit).hasStatus(HttpStatus.CREATED);
        Integer id = alan(kayit, "$.id");
        assertThat(id.longValue()).isNotEqualTo(baskasi.id());
        MvcTestResult hesap = mvc.get().uri("/api/users/" + id)
                .header(HttpHeaders.AUTHORIZATION, users.admin().bearer()).exchange();
        assertThat(hesap).bodyJson().extractingPath("$.roles").asArray().containsExactly("ROLE_USER");
        assertThat(hesap).bodyJson().extractingPath("$.enabled").isEqualTo(true);
    }

    @ParameterizedTest
    @CsvSource(textBlock = """
            username, ab
            username, ali veli
            username, aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa
            password, 1234567
            password, 1234567890123456789012345678901234567890123456789012345678901234567890123
            email, bozuk-eposta
            email, ''
            displayName, '   '
            """)
    void register_invalid(String alanAdi, String deger) {
        String ad = yeniAd();
        String kullaniciAdi = alanAdi.equals("username") ? deger : ad;
        String eposta = alanAdi.equals("email") ? deger : ad + "@example.com";
        String parola = alanAdi.equals("password") ? deger : PAROLA;
        String gorunenAd = alanAdi.equals("displayName") ? deger : "Yeni Üye";

        MvcTestResult kayit = gonder("/api/auth/register", """
                {"username": "%s", "email": "%s", "displayName": "%s", "password": "%s"}
                """.formatted(kullaniciAdi, eposta, gorunenAd, parola));

        assertThat(kayit).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(kayit).bodyJson().extractingPath("$.fieldErrors[*].field").asArray().containsOnly(alanAdi);
    }

    @Test
    void register_duplicateUsername() {
        String ad = "Ayse-" + yeniAd();
        assertThat(kaydol(ad, yeniAd() + "@example.com", PAROLA)).hasStatus(HttpStatus.CREATED);

        MvcTestResult ikinci = kaydol(ad.toLowerCase(java.util.Locale.ROOT), yeniAd() + "@example.com", PAROLA);

        assertThat(ikinci).hasStatus(HttpStatus.CONFLICT);
        assertThat(ikinci).bodyJson().extractingPath("$.message").isEqualTo("Kullanıcı adı zaten kullanılıyor");
    }

    @Test
    void register_duplicateEmail() {
        String eposta = yeniAd() + "@example.com";
        assertThat(kaydol(yeniAd(), eposta, PAROLA)).hasStatus(HttpStatus.CREATED);

        MvcTestResult ikinci = kaydol(yeniAd(), eposta.toUpperCase(java.util.Locale.ROOT), PAROLA);

        assertThat(ikinci).hasStatus(HttpStatus.CONFLICT);
        assertThat(ikinci).bodyJson().extractingPath("$.message").isEqualTo("E-posta zaten kullanılıyor");
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void register_parallelSameName_oneCreatedOneConflict(CapturedOutput cikti) throws Exception {
        String ad = yeniAd();
        // İki istek de "ad boşta" cevabını aldıktan sonra yazsın; geriye yalnız benzersiz indeks kalır.
        CyclicBarrier ikisiDeBaktiktanSonra = new CyclicBarrier(2);
        doAnswer(cagri -> {
            Object bulunan = cagri.callRealMethod();
            ikisiDeBaktiktanSonra.await(10, TimeUnit.SECONDS);
            return bulunan;
        }).when(baglam.getBean(UserRepository.class)).findByUsername(ad);

        List<Integer> durumlar = birlikte(
                () -> kaydol(ad, "bir-" + ad + "@example.com", PAROLA),
                () -> kaydol(ad, "iki-" + ad + "@example.com", PAROLA));

        assertThat(durumlar).containsExactlyInAnyOrder(201, 409);
        assertThat(cikti.getAll())
                .contains("users.UKr43af9ap4edm43mmtq01oddj6")
                .doesNotContain(ad + "@example.com");
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void patchMe_parallelSameEmail_oneOkOneConflict(CapturedOutput cikti) throws Exception {
        TestUser bir = users.create();
        TestUser iki = users.create();
        String eposta = yeniAd() + "@example.com";
        CyclicBarrier ikisiDeBaktiktanSonra = new CyclicBarrier(2);
        doAnswer(cagri -> {
            Object bulunan = cagri.callRealMethod();
            ikisiDeBaktiktanSonra.await(10, TimeUnit.SECONDS);
            return bulunan;
        }).when(baglam.getBean(UserRepository.class)).findByEmail(eposta);
        String govde = "{\"email\": \"" + eposta + "\"}";

        List<Integer> durumlar = birlikte(() -> benDegistir(bir, govde), () -> benDegistir(iki, govde));

        assertThat(durumlar).containsExactlyInAnyOrder(200, 409);
        assertThat(cikti.getAll())
                .contains("users.UK6dotkott2kjsp8vw4d0m25fb7")
                .doesNotContain(eposta);
    }

    @Test
    void patchMe_inFlight_doesNotReenableAccountDisabledMeanwhile() throws Exception {
        TestUser kullanici = users.create();

        benDegistirirken(kullanici, () -> assertThat(mvc.patch().uri("/api/users/" + kullanici.id())
                .header(HttpHeaders.AUTHORIZATION, users.admin().bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"enabled\": false}")).hasStatus(HttpStatus.OK));

        assertThat(girisYap(kullanici.username(), TestUsers.PASSWORD)).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void patchMe_inFlight_doesNotRestoreOldPassword() throws Exception {
        TestUser kullanici = users.create();

        benDegistirirken(kullanici, () -> assertThat(parolaDegistir(kullanici, TestUsers.PASSWORD, PAROLA))
                .hasStatus(HttpStatus.NO_CONTENT));

        assertThat(girisYap(kullanici.username(), TestUsers.PASSWORD)).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(girisYap(kullanici.username(), PAROLA)).hasStatus(HttpStatus.OK);
    }

    @Test
    void me_withoutToken_returns401() {
        assertThat(mvc.get().uri("/api/me")).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @Test
    void patchMe_changesOnlySentFields() {
        TestUser kullanici = users.create();

        MvcTestResult adDegisti = benDegistir(kullanici, "{\"displayName\": \"Yeni Ad\"}");

        assertThat(adDegisti).hasStatus(HttpStatus.OK);
        assertThat(adDegisti).bodyJson().extractingPath("$.displayName").isEqualTo("Yeni Ad");
        assertThat(adDegisti).bodyJson().extractingPath("$.email")
                .isEqualTo(kullanici.username() + "@example.com");

        String eposta = yeniAd() + "@example.com";
        assertThat(benDegistir(kullanici, "{\"email\": \"" + eposta + "\", \"username\": \"baska\"}"))
                .hasStatus(HttpStatus.OK);

        MvcTestResult ben = benGetir(kullanici.bearer());
        assertThat(ben).bodyJson().extractingPath("$.email").isEqualTo(eposta);
        assertThat(ben).bodyJson().extractingPath("$.displayName").isEqualTo("Yeni Ad");
        assertThat(ben).bodyJson().extractingPath("$.username").isEqualTo(kullanici.username());
    }

    @Test
    void patchMe_withId_returns400() {
        TestUser kullanici = users.create();

        assertThat(benDegistir(kullanici, "{\"id\": " + kullanici.id() + ", \"displayName\": \"X\"}"))
                .hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(benGetir(kullanici.bearer())).bodyJson().extractingPath("$.displayName")
                .isEqualTo(kullanici.username());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"email\": \"\"}", "{\"email\": \"bozuk\"}",
            "{\"displayName\": \"\"}", "{\"displayName\": \"   \"}"})
    void patchMe_invalid_returns400(String govde) {
        assertThat(benDegistir(users.create(), govde)).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void patchMe_emailOfSomeoneElse_returns409_ownEmailIsFine() {
        TestUser kullanici = users.create();
        TestUser baskasi = users.create();

        assertThat(benDegistir(kullanici, "{\"email\": \"" + baskasi.username() + "@example.com\"}"))
                .hasStatus(HttpStatus.CONFLICT);
        assertThat(benDegistir(kullanici, "{\"email\": \"" + kullanici.username() + "@example.com\"}"))
                .hasStatus(HttpStatus.OK);
    }

    @Test
    void changePassword_wrongCurrent_returns400() {
        TestUser kullanici = users.create();

        MvcTestResult sonuc = parolaDegistir(kullanici, "Yanlis.2026!", PAROLA);

        assertThat(sonuc).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(sonuc).bodyJson().extractingPath("$.message").isEqualTo("Mevcut parola hatalı");
        assertThat(girisYap(kullanici.username(), TestUsers.PASSWORD)).hasStatus(HttpStatus.OK);
    }

    @Test
    void changePassword_replacesOldPassword() {
        TestUser kullanici = users.create();

        assertThat(parolaDegistir(kullanici, TestUsers.PASSWORD, PAROLA)).hasStatus(HttpStatus.NO_CONTENT);

        assertThat(girisYap(kullanici.username(), TestUsers.PASSWORD)).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(girisYap(kullanici.username(), PAROLA)).hasStatus(HttpStatus.OK);
    }

    @ParameterizedTest
    @ValueSource(strings = {"1234567", "1234567890123456789012345678901234567890123456789012345678901234567890123"})
    void changePassword_invalidNewPassword_returns400(String yeniParola) {
        MvcTestResult sonuc = parolaDegistir(users.create(), TestUsers.PASSWORD, yeniParola);

        assertThat(sonuc).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(sonuc).bodyJson().extractingPath("$.fieldErrors[*].field").asArray()
                .containsOnly("newPassword");
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void passwordAndEmail_neverLogged(CapturedOutput cikti) {
        String ad = yeniAd();
        String eposta = ad + "@gizli.example.com";
        String yeniEposta = yeniAd() + "@gizli.example.com";
        String yeniParola = "Degisen.2026!";
        String kisaParola = "Ks.26!x";
        String bozukEposta = "bozuk-adres.gizli.example.com";
        List<String> kayitlar;

        // Spring ayrıntılı düzeylerde istek ve cevap gövdelerini de yazar.
        try (CapturedLogs bizim = new CapturedLogs("com.roommates");
             CapturedLogs springin = new CapturedLogs("org.springframework")) {
            assertThat(kaydol(ad, eposta, PAROLA)).hasStatus(HttpStatus.CREATED);
            String yetki = "Bearer " + alan(girisYap(ad, PAROLA), "$.accessToken");
            assertThat(mvc.patch().uri("/api/me").header(HttpHeaders.AUTHORIZATION, yetki)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"email\": \"" + yeniEposta + "\"}")).hasStatus(HttpStatus.OK);
            assertThat(mvc.put().uri("/api/me/password").header(HttpHeaders.AUTHORIZATION, yetki)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"currentPassword\": \"" + PAROLA + "\", \"newPassword\": \"" + yeniParola + "\"}"))
                    .hasStatus(HttpStatus.NO_CONTENT);
            // Reddedilen değerler de günlüğe yazılmamalı.
            assertThat(kaydol(yeniAd(), yeniAd() + "@example.com", kisaParola)).hasStatus(HttpStatus.BAD_REQUEST);
            assertThat(kaydol(yeniAd(), bozukEposta, PAROLA)).hasStatus(HttpStatus.BAD_REQUEST);
            assertThat(mvc.put().uri("/api/me/password").header(HttpHeaders.AUTHORIZATION, yetki)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"currentPassword\": \"" + PAROLA + "\", \"newPassword\": \"" + kisaParola + "\"}"))
                    .hasStatus(HttpStatus.BAD_REQUEST);
            assertThat(mvc.patch().uri("/api/me").header(HttpHeaders.AUTHORIZATION, yetki)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"email\": \"" + bozukEposta + "\"}")).hasStatus(HttpStatus.BAD_REQUEST);
            assertThat(springin.messages())
                    .anyMatch(kayit -> kayit.contains("RegisterRequest"))
                    .anyMatch(kayit -> kayit.contains("PasswordChangeRequest"))
                    .anyMatch(kayit -> kayit.contains("MeResponse"));
            kayitlar = List.of(bizim.messages().toString(), springin.messages().toString(), cikti.getAll());
        }

        assertThat(kayitlar).allSatisfy(metin ->
                assertThat(metin).doesNotContain(PAROLA, yeniParola, kisaParola, eposta, yeniEposta, bozukEposta));
    }

    /** E-posta değiştiren PATCH'i, kullanıcıyı okumuş ama henüz yazmamışken bekletip araya başka işlem sokar. */
    private void benDegistirirken(TestUser kullanici, Runnable arada) throws Exception {
        String eposta = yeniAd() + "@example.com";
        CountDownLatch okudu = new CountDownLatch(1);
        CountDownLatch devam = new CountDownLatch(1);
        doAnswer(cagri -> {
            okudu.countDown();
            assertThat(devam.await(10, TimeUnit.SECONDS)).isTrue();
            return cagri.callRealMethod();
        }).when(baglam.getBean(UserRepository.class))
                .update(argThat((User k) -> k != null && eposta.equals(k.getEmail())));

        CompletableFuture<MvcTestResult> bekleyen = CompletableFuture.supplyAsync(
                () -> benDegistir(kullanici, "{\"email\": \"" + eposta + "\"}"));
        try {
            assertThat(okudu.await(10, TimeUnit.SECONDS)).isTrue();
            arada.run();
        } finally {
            devam.countDown();
        }
        assertThat(bekleyen.get(30, TimeUnit.SECONDS)).hasStatus(HttpStatus.OK);
    }

    private static List<Integer> birlikte(Supplier<MvcTestResult> bir, Supplier<MvcTestResult> iki)
            throws Exception {
        CompletableFuture<MvcTestResult> ilk = CompletableFuture.supplyAsync(bir);
        CompletableFuture<MvcTestResult> ikinci = CompletableFuture.supplyAsync(iki);
        return List.of(
                ilk.get(30, TimeUnit.SECONDS).getResponse().getStatus(),
                ikinci.get(30, TimeUnit.SECONDS).getResponse().getStatus());
    }

    private static String yeniAd() {
        return "uye-" + UUID.randomUUID().toString().substring(0, 8);
    }

    private MvcTestResult kaydol(String kullaniciAdi, String eposta, String parola) {
        return gonder("/api/auth/register", """
                {"username": "%s", "email": "%s", "displayName": "Yeni Üye", "password": "%s"}
                """.formatted(kullaniciAdi, eposta, parola));
    }

    private MvcTestResult girisYap(String kullaniciAdi, String parola) {
        return gonder("/api/auth/login",
                "{\"username\": \"" + kullaniciAdi + "\", \"password\": \"" + parola + "\"}");
    }

    private MvcTestResult gonder(String yol, String govde) {
        return mvc.post().uri(yol).contentType(MediaType.APPLICATION_JSON).content(govde).exchange();
    }

    private MvcTestResult benGetir(String yetki) {
        return mvc.get().uri("/api/me").header(HttpHeaders.AUTHORIZATION, yetki).exchange();
    }

    private MvcTestResult benDegistir(TestUser kullanici, String govde) {
        return mvc.patch().uri("/api/me")
                .header(HttpHeaders.AUTHORIZATION, kullanici.bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .content(govde)
                .exchange();
    }

    private MvcTestResult parolaDegistir(TestUser kullanici, String mevcut, String yeni) {
        return mvc.put().uri("/api/me/password")
                .header(HttpHeaders.AUTHORIZATION, kullanici.bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"currentPassword\": \"" + mevcut + "\", \"newPassword\": \"" + yeni + "\"}")
                .exchange();
    }

    private static <T> T alan(MvcTestResult sonuc, String yol) {
        return JsonPath.read(new String(sonuc.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8), yol);
    }
}
