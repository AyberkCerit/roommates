package com.roommates.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doAnswer;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import com.jayway.jsonpath.JsonPath;

import com.roommates.common.error.ForbiddenOperationException;
import com.roommates.common.security.TokenService;
import com.roommates.common.web.PageQuery;
import com.roommates.common.web.PageResponse;
import com.roommates.support.AbstractIT;
import com.roommates.support.CapturedLogs;
import com.roommates.support.TestUsers;
import com.roommates.support.TestUsers.TestUser;
import com.roommates.user.UserRepository;
import com.roommates.user.UserService;
import com.roommates.user.dto.UserResponse;

@Import(AuthIT.ErrorProbeController.class)
@MockitoSpyBean(types = UserRepository.class)
class AuthIT extends AbstractIT {
    private static final String HATALI_GIRIS = "Kullanıcı adı veya parola hatalı";
    private static final String GECERSIZ_TOKEN = "Token geçersiz veya süresi dolmuş";
    private static final String YETKI_YOK = "Bu işlem için yetkiniz yok";

    private ApplicationContext baglam;

    @BeforeEach
    void hazirla(ApplicationContext baglam) {
        this.baglam = baglam;
    }

    @Test
    void login_returnsUsableToken() {
        TestUser kullanici = users.create();

        MvcTestResult giris = girisYap(kullanici.username(), TestUsers.PASSWORD);

        assertThat(giris).hasStatus(HttpStatus.OK);
        assertThat(giris).bodyJson().extractingPath("$.tokenType").isEqualTo("Bearer");
        assertThat(giris).bodyJson().extractingPath("$.expiresInSeconds").isEqualTo(3600);
        assertThat(getir("/api/rooms", "Bearer " + alan(giris, "$.accessToken"))).hasStatus(HttpStatus.OK);
    }

    @Test
    void login_wrongPassword() {
        TestUser kullanici = users.create();

        assertHata(girisYap(kullanici.username(), "Yanlis.2026!"),
                HttpStatus.UNAUTHORIZED, HATALI_GIRIS, "/api/auth/login");
    }

    @Test
    void login_unknownUser() {
        assertHata(girisYap("boyle-biri-yok", TestUsers.PASSWORD),
                HttpStatus.UNAUTHORIZED, HATALI_GIRIS, "/api/auth/login");
    }

    @Test
    void login_disabledUser() {
        TestUser kullanici = users.create();
        pasiflestir(kullanici);

        assertHata(girisYap(kullanici.username(), TestUsers.PASSWORD),
                HttpStatus.UNAUTHORIZED, "Hesap pasif", "/api/auth/login");
        // Parolayı bilmeyen, hesabın var olduğunu öğrenemez.
        assertHata(girisYap(kullanici.username(), "Yanlis.2026!"),
                HttpStatus.UNAUTHORIZED, HATALI_GIRIS, "/api/auth/login");
    }

    @Test
    void login_nameMovesToAnotherAccountMeanwhile_tokenStaysWithVerifiedAccount() {
        TestUser dogrulanan = users.create();
        TestUser baskasi = users.create();
        JdbcTemplate veritabani = baglam.getBean(JdbcTemplate.class);
        // Parolası denetlenecek hesap okunduktan hemen sonra adı başka hesaba geçer.
        doAnswer(cagri -> {
            Object okunan = cagri.callRealMethod();
            veritabani.update("UPDATE users SET username = ? WHERE id = ?",
                    "eski-" + dogrulanan.username(), dogrulanan.id());
            veritabani.update("UPDATE users SET username = ? WHERE id = ?",
                    dogrulanan.username(), baskasi.id());
            return okunan;
        }).when(baglam.getBean(UserRepository.class)).findByUsernameWithRoles(dogrulanan.username());

        MvcTestResult giris = girisYap(dogrulanan.username(), TestUsers.PASSWORD);

        assertThat(giris).hasStatus(HttpStatus.OK);
        assertThat(baglam.getBean(JwtDecoder.class).decode(alan(giris, "$.accessToken")).getSubject())
                .isEqualTo(dogrulanan.id().toString());
    }

    @Test
    void login_blankFields_returns400() {
        MvcTestResult giris = girisYap("", "");

        assertThat(giris).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(giris).bodyJson().extractingPath("$.fieldErrors[*].field").asArray()
                .containsExactlyInAnyOrder("username", "password");
    }

    // İstemci sakladığı eski token'ı her isteğe ekleyebilir; giriş ve kayıt bu yüzden kilitlenmemeli (HSP-04).
    @Test
    void loginAndRegister_ignoreOldOrBrokenToken() {
        TestUser kullanici = users.create();
        Clock altmisBirDakikaOnce = Clock.offset(Clock.systemUTC(), Duration.ofMinutes(-61));
        TokenService eskiServis = new TokenService(baglam.getBean(JwtEncoder.class), altmisBirDakikaOnce, 60);
        String eski = "Bearer " + eskiServis.issue(kullanici.id()).accessToken();
        String ad = "eski-" + kullanici.username();

        for (String yetki : List.of(eski, "Bearer bozuk", "Bearer iki parça")) {
            assertThat(mvc.post().uri("/api/auth/login").header(HttpHeaders.AUTHORIZATION, yetki)
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"username\": \"" + kullanici.username() + "\", \"password\": \""
                            + TestUsers.PASSWORD + "\"}"))
                    .as(yetki).hasStatus(HttpStatus.OK);
        }
        assertThat(mvc.post().uri("/api/auth/register").header(HttpHeaders.AUTHORIZATION, "Bearer bozuk")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\": \"" + ad + "\", \"email\": \"" + ad + "@example.com\", "
                        + "\"displayName\": \"Eski Token\", \"password\": \"" + TestUsers.PASSWORD + "\"}"))
                .hasStatus(HttpStatus.CREATED);
        // Başka her yolda token denetlenir; adı /api/auth ile başlamak yetmez.
        assertTokenReddedilirYol("/api/me");
        assertTokenReddedilirYol("/api/authX");
        assertTokenReddedilirYol("/actuator/health");
    }

    @Test
    void healthAndInfo_openForGetAndHead_notForWriting() {
        for (String yol : List.of("/actuator/health", "/actuator/info")) {
            assertThat(mvc.get().uri(yol)).as("GET " + yol).hasStatus(HttpStatus.OK);
            assertThat(mvc.method(HttpMethod.HEAD).uri(yol)).as("HEAD " + yol).hasStatus(HttpStatus.OK);
            assertThat(mvc.post().uri(yol)).as("POST " + yol).hasStatus(HttpStatus.UNAUTHORIZED);
            assertThat(mvc.delete().uri(yol)).as("DELETE " + yol).hasStatus(HttpStatus.UNAUTHORIZED);
        }
    }

    @Test
    void noSessionCookie_isSet() {
        TestUser kullanici = users.create();

        for (MvcTestResult cevap : List.of(girisYap(kullanici.username(), TestUsers.PASSWORD),
                getir("/api/rooms", kullanici.bearer()), getir("/api/rooms", null))) {
            assertThat(cevap).doesNotContainHeader(HttpHeaders.SET_COOKIE);
            assertThat(cevap.getResponse().getCookies()).isEmpty();
            assertThat(cevap.getRequest().getSession(false)).isNull();
        }
    }

    @Test
    void withoutToken_returns401() {
        assertHata(getir("/api/rooms", null),
                HttpStatus.UNAUTHORIZED, "Kimlik doğrulaması gerekli", "/api/rooms");
    }

    @Test
    void httpBasic_isNotAccepted() {
        TestUser kullanici = users.create();
        String basic = Base64.getEncoder().encodeToString(
                (kullanici.username() + ":" + TestUsers.PASSWORD).getBytes(StandardCharsets.UTF_8));

        assertHata(getir("/api/rooms", "Basic " + basic),
                HttpStatus.UNAUTHORIZED, "Kimlik doğrulaması gerekli", "/api/rooms");
    }

    @Test
    void token_expired() {
        TestUser kullanici = users.create();
        Clock altmisBirDakikaOnce = Clock.offset(Clock.systemUTC(), Duration.ofMinutes(-61));
        TokenService eskiServis = new TokenService(baglam.getBean(JwtEncoder.class), altmisBirDakikaOnce, 60);

        assertTokenReddedilir("Bearer " + eskiServis.issue(kullanici.id()).accessToken());
    }

    @Test
    void token_tampered() {
        String[] kendi = users.create().bearer().split("\\.");
        String[] yonetici = users.admin().bearer().split("\\.");

        // Yöneticinin içeriği, sıradan kullanıcının imzasıyla.
        assertTokenReddedilir(kendi[0] + "." + yonetici[1] + "." + kendi[2]);
    }

    @Test
    void token_algNone() {
        String icerik = users.admin().bearer().split("\\.")[1];
        String baslik = Base64.getUrlEncoder().withoutPadding()
                .encodeToString("{\"alg\":\"none\"}".getBytes(StandardCharsets.UTF_8));

        assertTokenReddedilir("Bearer " + baslik + "." + icerik + ".");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = "abc")
    void token_whoseSubjectIsNotAUserId(String sub) {
        Instant simdi = Instant.now();
        JwtClaimsSet.Builder icerik = JwtClaimsSet.builder()
                .issuer("roommates").issuedAt(simdi).expiresAt(simdi.plusSeconds(60));
        if (sub != null) {
            icerik.subject(sub);
        }
        String token = baglam.getBean(JwtEncoder.class)
                .encode(JwtEncoderParameters.from(icerik.build())).getTokenValue();

        assertTokenReddedilir("Bearer " + token);
    }

    @Test
    void token_ofUserDisabledAfterLogin() {
        TestUser kullanici = users.create();
        assertThat(getir("/api/rooms", kullanici.bearer())).hasStatus(HttpStatus.OK);

        pasiflestir(kullanici);

        assertTokenReddedilir(kullanici.bearer());
    }

    @Test
    void token_ofDeletedUser() {
        TestUser kullanici = users.create();
        assertThat(getir("/api/rooms", kullanici.bearer())).hasStatus(HttpStatus.OK);

        assertThat(mvc.delete().uri("/api/users/" + kullanici.id())
                .header(HttpHeaders.AUTHORIZATION, users.admin().bearer())).hasStatus(HttpStatus.NO_CONTENT);

        assertTokenReddedilir(kullanici.bearer());
    }

    @Test
    void renamedUser_keepsIdentity() {
        TestUser ilk = users.create();
        kullaniciyiDegistir(ilk, "{\"username\": \"yeni-" + ilk.username() + "\"}");
        // Boşalan adı başkası alır; eski token yine ilk kullanıcıya ait olmalı.
        TestUser ikinci = users.create();
        kullaniciyiDegistir(ikinci, "{\"username\": \"" + ilk.username() + "\"}");

        MvcTestResult oda = mvc.post().uri("/api/rooms")
                .header(HttpHeaders.AUTHORIZATION, ilk.bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\": \"Kimlik\", \"type\": \"WATCH\", \"visibility\": \"PUBLIC\", \"maxMembers\": 4}")
                .exchange();

        assertThat(oda).hasStatus(HttpStatus.CREATED);
        assertThat(oda).bodyJson().extractingPath("$.ownerId").isEqualTo(ilk.id().intValue());
        assertThat(oda).bodyJson().extractingPath("$.ownerUsername").isEqualTo("yeni-" + ilk.username());
    }

    @Test
    void authorities_areReadFromDatabaseOnEveryRequest() {
        TestUser kullanici = users.create();
        assertThat(getir("/api/users", kullanici.bearer())).hasStatus(HttpStatus.FORBIDDEN);

        kullaniciyiDegistir(kullanici, "{\"roles\": [\"ROLE_USER\", \"ROLE_ADMIN\"]}");

        assertThat(getir("/api/users", kullanici.bearer())).hasStatus(HttpStatus.OK);
    }

    @Test
    void nonAdmin_users_returns403NotFiveHundred() {
        assertHata(getir("/api/users", users.create().bearer()),
                HttpStatus.FORBIDDEN, YETKI_YOK, "/api/users");
    }

    @Test
    void nonAdmin_actuatorMetrics_returns403() {
        assertHata(getir("/actuator/metrics", users.create().bearer()),
                HttpStatus.FORBIDDEN, YETKI_YOK, "/actuator/metrics");
        assertThat(getir("/actuator/metrics", users.admin().bearer())).hasStatus(HttpStatus.OK);
        assertThat(getir("/actuator/health", null)).hasStatus(HttpStatus.OK);
    }

    @Test
    void serviceAccessDenied_returns403() {
        assertHata(getir("/api/test/users", users.create().bearer()),
                HttpStatus.FORBIDDEN, YETKI_YOK, "/api/test/users");
        assertThat(getir("/api/test/users", users.admin().bearer())).hasStatus(HttpStatus.OK);
    }

    @Test
    void forbiddenOperation_returns403WithItsOwnMessage() {
        assertHata(getir("/api/test/forbidden", users.create().bearer()),
                HttpStatus.FORBIDDEN, "Yalnız oda sahibi silebilir", "/api/test/forbidden");
    }

    @Test
    void authenticationInfrastructureFailure_returns500() {
        TestUser kullanici = users.create();

        try (CapturedLogs kayitlar = new CapturedLogs("com.roommates")) {
            assertHata(getir("/api/test/infrastructure", kullanici.bearer()),
                    HttpStatus.INTERNAL_SERVER_ERROR, "Beklenmeyen bir hata oluştu", "/api/test/infrastructure");
            assertThat(kayitlar.messages()).anyMatch(kayit -> kayit.startsWith("Beklenmeyen hata"));
        }
    }

    @Test
    void cors_allowedOrigin() {
        assertThat(onIstek("http://localhost:5173")).hasStatus(HttpStatus.OK)
                .hasHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "http://localhost:5173");
        assertThat(onIstek("http://kotu.example.com"))
                .doesNotContainHeader(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN);
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void password_neverLogged(CapturedOutput cikti) {
        TestUser kullanici = users.create();
        String yanlisParola = "Yanlis.2026!";
        String token;
        List<String> kayitlar;

        // Spring ayrıntılı düzeylerde istek ve cevap gövdelerini de yazar.
        try (CapturedLogs bizim = new CapturedLogs("com.roommates");
             CapturedLogs springin = new CapturedLogs("org.springframework")) {
            token = alan(girisYap(kullanici.username(), TestUsers.PASSWORD), "$.accessToken");
            assertThat(getir("/api/rooms", "Bearer " + token)).hasStatus(HttpStatus.OK);
            girisYap(kullanici.username(), yanlisParola);
            assertThat(springin.messages()).anyMatch(kayit -> kayit.contains("LoginRequest"));
            kayitlar = List.of(bizim.messages().toString(), springin.messages().toString(), cikti.getAll());
        }

        assertThat(kayitlar).allSatisfy(metin ->
                assertThat(metin).doesNotContain(TestUsers.PASSWORD, yanlisParola, token));
    }

    private MvcTestResult girisYap(String kullaniciAdi, String parola) {
        return mvc.post().uri("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\": \"" + kullaniciAdi + "\", \"password\": \"" + parola + "\"}")
                .exchange();
    }

    private MvcTestResult getir(String yol, String yetki) {
        var istek = mvc.get().uri(yol);
        if (yetki != null) {
            istek.header(HttpHeaders.AUTHORIZATION, yetki);
        }
        return istek.exchange();
    }

    private MvcTestResult onIstek(String kaynak) {
        return mvc.method(HttpMethod.OPTIONS).uri("/api/rooms")
                .header(HttpHeaders.ORIGIN, kaynak)
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "PATCH")
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "authorization, content-type")
                .exchange();
    }

    private void pasiflestir(TestUser kullanici) {
        kullaniciyiDegistir(kullanici, "{\"enabled\": false}");
    }

    private void kullaniciyiDegistir(TestUser kullanici, String govde) {
        assertThat(mvc.patch().uri("/api/users/" + kullanici.id())
                .header(HttpHeaders.AUTHORIZATION, users.admin().bearer())
                .contentType(MediaType.APPLICATION_JSON)
                .content(govde)).hasStatus(HttpStatus.OK);
    }

    private void assertTokenReddedilir(String yetki) {
        assertHata(getir("/api/rooms", yetki), HttpStatus.UNAUTHORIZED, GECERSIZ_TOKEN, "/api/rooms");
    }

    private void assertTokenReddedilirYol(String yol) {
        assertHata(getir(yol, "Bearer bozuk"), HttpStatus.UNAUTHORIZED, GECERSIZ_TOKEN, yol);
    }

    private static void assertHata(MvcTestResult sonuc, HttpStatus durum, String mesaj, String yol) {
        assertThat(sonuc).hasStatus(durum);
        assertThat(sonuc).bodyJson().extractingPath("$.timestamp").isNotNull();
        assertThat(sonuc).bodyJson().extractingPath("$.status").isEqualTo(durum.value());
        assertThat(sonuc).bodyJson().extractingPath("$.error").isEqualTo(durum.getReasonPhrase());
        assertThat(sonuc).bodyJson().extractingPath("$.message").isEqualTo(mesaj);
        assertThat(sonuc).bodyJson().extractingPath("$.path").isEqualTo(yol);
        if (durum == HttpStatus.UNAUTHORIZED) {
            assertThat(sonuc).hasHeader(HttpHeaders.WWW_AUTHENTICATE, "Bearer");
        }
    }

    private static String alan(MvcTestResult sonuc, String yol) {
        return JsonPath.read(new String(sonuc.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8), yol);
    }

    /** Servisten ve koddan çıkan hataların nasıl eşlendiğini gösteren uçlar. */
    @RestController
    static class ErrorProbeController {
        private final UserService kullaniciServisi;

        ErrorProbeController(UserService kullaniciServisi) {
            this.kullaniciServisi = kullaniciServisi;
        }

        @GetMapping("/api/test/users")
        PageResponse<UserResponse> kullanicilar() {
            return kullaniciServisi.findAll(null, new PageQuery(0, 20, null));
        }

        @GetMapping("/api/test/forbidden")
        void yasakIslem() {
            throw new ForbiddenOperationException("Yalnız oda sahibi silebilir");
        }

        @GetMapping("/api/test/infrastructure")
        void altyapiHatasi() {
            throw new AuthenticationServiceException("Veritabanına ulaşılamadı");
        }
    }
}
