package com.roommates.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Supplier;
import java.util.stream.Stream;

import javax.sql.DataSource;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.LoggingEvent;
import com.jayway.jsonpath.JsonPath;
import jakarta.validation.Validator;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.slf4j.Logger;
import org.springframework.boot.Banner;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.logging.logback.StructuredLogEncoder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.core.env.Environment;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.assertj.MockMvcTester;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import com.roommates.RoomMatesApplication;
import com.roommates.support.CapturedLogs;
import com.roommates.support.TestDatabase;
import com.roommates.support.TestUsers;
import com.roommates.user.UserSeeder;
import com.roommates.user.UserService;

/**
 * Canlı profil ve profilsiz açılış. Tek uygulama bağlamı canlı profille açılır; test profili kullanılmaz,
 * böylece ana yapılandırmanın gerçekte ne verdiği görülür.
 */
@SpringBootTest(properties = {
        "JWT_SECRET=canli-profil-testinin-anahtari-0123456789",
        "SEED_ADMIN_PASSWORD=",
        "CORS_ALLOWED_ORIGINS=http://localhost:5173",
        "spring.ai.ollama.base-url=http://127.0.0.1:1",
        "roommates.coach.warm-up=false",
        "roommates.coach.index-file=target/coach/knowledge-index.json"})
@AutoConfigureMockMvc
@ActiveProfiles("prod")
@Import(TestUsers.class)
class ProfileIT {
    private static final TestDatabase.Schema SEMA = TestDatabase.createSchema();
    private static final String BASLIK = "X-Request-Id";

    /** Uygulamanın kendi DB_* değişkenleri verilir; canlı profilin eşlemesi de böylece denenir. */
    @DynamicPropertySource
    static void veritabaniAyarlari(DynamicPropertyRegistry ayarlar) {
        ayarlar.add("DB_URL", SEMA::url);
        ayarlar.add("DB_USERNAME", SEMA::username);
        ayarlar.add("DB_PASSWORD", SEMA::password);
    }

    @Test
    void prod_hasNoSampleUsers(ApplicationContext baglam) {
        var veritabani = new JdbcTemplate(baglam.getBean(DataSource.class));

        assertThat(veritabani.queryForObject(
                "SELECT COUNT(*) FROM users WHERE username IN ('admin', 'ayse', 'mehmet', 'pasif')", Integer.class))
                .isZero();
    }

    @Test
    void prod_createsOnlyAdmin_whenItsPasswordIsGiven(ApplicationContext baglam) {
        var veritabani = new JdbcTemplate(baglam.getBean(DataSource.class));
        var islem = new TransactionTemplate(baglam.getBean(PlatformTransactionManager.class));

        islem.executeWithoutResult(durum -> {
            durum.setRollbackOnly();

            seeder(baglam, "Canli.Parola.2026").run(null);
            String ozet = veritabani.queryForObject("SELECT password FROM users WHERE username = 'admin'",
                    String.class);
            seeder(baglam, "Baska.Parola.2026").run(null);

            assertThat(veritabani.queryForObject("SELECT password FROM users WHERE username = 'admin'",
                    String.class)).isEqualTo(ozet).doesNotContain("Canli");
            assertThat(veritabani.queryForList(
                    "SELECT username FROM users WHERE username IN ('admin', 'ayse', 'mehmet', 'pasif')",
                    String.class)).containsExactly("admin");
        });
    }

    @Test
    void adminPasswordBreakingTheRegistrationRule_stopsTheStart(ApplicationContext baglam) {
        for (String parola : List.of("kisa-12", "u".repeat(73))) {
            assertThatThrownBy(() -> seeder(baglam, parola))
                    .hasMessageContaining("SEED_ADMIN_PASSWORD")
                    .hasMessageNotContaining(parola);
        }
    }

    @Test
    void prod_swaggerIsNotPublic(ApplicationContext baglam) {
        for (String yol : List.of("/v3/api-docs", "/v3/api-docs/swagger-config", "/swagger-ui.html",
                "/swagger-ui/index.html")) {
            MvcTestResult cevap = mvc(baglam).get().uri(yol).exchange();

            assertThat(cevap).as(yol).hasStatus(404);
            assertThat(govde(cevap)).containsOnlyKeys("timestamp", "status", "error", "message", "path");
        }
    }

    @Test
    void prod_healthShowsOnlyStatus_evenToAdmin(ApplicationContext baglam) {
        var admin = baglam.getBean(TestUsers.class).admin();

        MvcTestResult cevap = mvc(baglam).get().uri("/actuator/health")
                .header(HttpHeaders.AUTHORIZATION, admin.bearer()).exchange();

        assertThat(cevap).hasStatusOk();
        assertThat(govde(cevap)).doesNotContainKeys("components", "details").containsEntry("status", "UP");
        for (String grup : List.of("liveness", "readiness")) {
            MvcTestResult grupCevabi = mvc(baglam).get().uri("/actuator/health/" + grup).exchange();
            assertThat(grupCevabi).hasStatusOk();
            assertThat(govde(grupCevabi)).containsOnlyKeys("status");
        }
    }

    @Test
    void everyResponse_hasRequestId(ApplicationContext baglam) {
        // Güvenlik filtresinin satırları istek sürerken yazılır: kimlik süzgeci ondan önce çalışmış olmalı.
        try (CapturedLogs kayitlar = new CapturedLogs("org.springframework.security.web.FilterChainProxy")) {
            MvcTestResult cevap = mvc(baglam).get().uri("/api/rooms").exchange();

            assertThat(cevap).hasStatus(401);
            String kimlik = cevap.getResponse().getHeader(BASLIK);
            assertThat(UUID.fromString(kimlik)).isNotNull();
            assertThat(kayitlar.events()).isNotEmpty()
                    .extracting(kayit -> kayit.getMDCPropertyMap().get("requestId"))
                    .containsOnly(kimlik);
        }
        for (String yol : List.of("/actuator/health", "/yok")) {
            assertThat(mvc(baglam).get().uri(yol).exchange().getResponse().getHeader(BASLIK)).isNotBlank();
        }
    }

    @Test
    void clientRequestId_isTakenOnlyWhenWellFormed(ApplicationContext baglam) {
        for (String gecerli : List.of("istemci-42", "a".repeat(64))) {
            assertThat(donenKimlik(baglam, gecerli)).isEqualTo(gecerli);
        }
        List<String> gecersizler = List.of("a".repeat(65), "bosluk var", "alt_cizgi", "tirnak\"li", "çğ",
                "iki\nsatir");
        // Bütün günlük dalları: reddedilen değer ne iletide ne de kimlik alanında görünmeli.
        try (CapturedLogs kayitlar = new CapturedLogs(Logger.ROOT_LOGGER_NAME)) {
            assertThat(UUID.fromString(donenKimlik(baglam, ""))).isNotNull();
            for (String gecersiz : gecersizler) {
                assertThat(UUID.fromString(donenKimlik(baglam, gecersiz))).isNotNull();
            }
            assertThat(kayitlar.events()).isNotEmpty().allSatisfy(kayit -> {
                for (String gecersiz : gecersizler) {
                    assertThat(kayit.getFormattedMessage()).doesNotContain(gecersiz);
                    assertThat(kayit.getMDCPropertyMap().values()).noneMatch(deger -> deger.contains(gecersiz));
                }
            });
        }
    }

    @Test
    void corsExposesTheRequestId(ApplicationContext baglam) {
        MvcTestResult cevap = mvc(baglam).get().uri("/actuator/health")
                .header(HttpHeaders.ORIGIN, "http://localhost:5173").exchange();

        assertThat(cevap.getResponse().getHeader(HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS)).isEqualTo(BASLIK);
    }

    @Test
    void prod_logIsOneJsonObjectPerLine(ApplicationContext baglam) {
        var gunlukBaglami = new LoggerContext();
        gunlukBaglami.putObject(Environment.class.getName(), baglam.getEnvironment());
        var kodlayici = new StructuredLogEncoder();
        kodlayici.setContext(gunlukBaglami);
        kodlayici.setFormat(baglam.getEnvironment().getRequiredProperty("logging.structured.format.console"));
        kodlayici.setCharset(StandardCharsets.UTF_8);
        kodlayici.start();
        String deger = "x\n{\"log.level\":\"FATAL\"}\r\n\",\"sahte\":\"1";
        var olay = new LoggingEvent(getClass().getName(), gunlukBaglami.getLogger("deneme"), Level.ERROR,
                "Değer: {}", new IllegalStateException(deger), new Object[] {deger});
        olay.setMDCPropertyMap(Map.of("requestId", "kimlik-1"));
        olay.setInstant(Instant.parse("2026-11-10T12:00:00Z"));

        String satir = new String(kodlayici.encode((ILoggingEvent) olay), StandardCharsets.UTF_8);

        assertThat(satir).endsWith("\n");
        assertThat(satir.strip()).doesNotContain("\n", "\r");
        JsonNode kayit = JsonMapper.shared().readTree(satir);
        assertThat(kayit.path("message").asString()).isEqualTo("Değer: " + deger);
        assertThat(kayit.path("requestId").asString()).isEqualTo("kimlik-1");
        assertThat(kayit.path("log").path("level").asString()).isEqualTo("ERROR");
        assertThat(kayit.path("error").path("stack_trace").asString()).contains("IllegalStateException", "\n");
        assertThat(kayit.has("sahte")).isFalse();
    }

    @Test
    void withoutProfile_isTheSafeSide() {
        Environment ayarlar = yukle();

        assertThat(ayarlar.getProperty("springdoc.api-docs.enabled")).isEqualTo("false");
        assertThat(ayarlar.getProperty("springdoc.swagger-ui.enabled")).isEqualTo("false");
        assertThat(ayarlar.getProperty("management.endpoint.health.show-details")).isEqualTo("never");
        assertThat(ayarlar.getProperty("roommates.seed.admin-password")).isEmpty();
        for (String anahtar : List.of("ayse-password", "mehmet-password", "inactive-password")) {
            assertThat(ayarlar.getProperty("roommates.seed." + anahtar)).isNull();
        }
        assertThat(yukle("--SEED_ADMIN_PASSWORD=verilen-parola").getProperty("roommates.seed.admin-password"))
                .isEqualTo("verilen-parola");
    }

    @Test
    void dev_switchesOnTheLocalConveniences() {
        Environment ayarlar = yukle("--spring.profiles.active=dev");

        assertThat(ayarlar.getProperty("springdoc.api-docs.enabled")).isEqualTo("true");
        assertThat(ayarlar.getProperty("springdoc.swagger-ui.enabled")).isEqualTo("true");
        assertThat(ayarlar.getProperty("management.endpoint.health.show-details")).isEqualTo("when-authorized");
        for (String anahtar : List.of("admin-password", "ayse-password", "mehmet-password", "inactive-password")) {
            assertThat(ayarlar.getProperty("roommates.seed." + anahtar)).isNotBlank();
        }
        assertThat(ayarlar.getProperty("logging.structured.format.console")).isNull();
    }

    @Test
    void bothProfiles_keepTheSilencedLoggers() {
        for (String profil : List.of("dev", "prod")) {
            Environment ayarlar = yukle("--spring.profiles.active=" + profil);

            assertThat(ayarlar.getProperty("logging.level.org.hibernate.orm.jdbc.error")).isEqualTo("off");
            assertThat(ayarlar.getProperty("logging.level.org.hibernate.orm.connections.pooling")).isEqualTo("warn");
            assertThat(ayarlar.getProperty("logging.level.org.springframework.web.client.DefaultRestClient"))
                    .isEqualTo("info");
            assertThat(ayarlar.getProperty("logging.level.root")).isNull();
        }
    }

    @Test
    void prod_missingSecret_failsFast() {
        assertThatThrownBy(() -> baslat("--spring.profiles.active=prod", "--DB_URL=jdbc:mysql://gizli-sunucu/x",
                "--DB_USERNAME=gizli-kullanici", "--DB_PASSWORD=gizli-parola"))
                .hasMessageContaining("JWT_SECRET")
                .satisfies(hata -> assertThat(hata.getMessage()).doesNotContain("gizli-"));
    }

    @Test
    void prod_missingOrBlankVariables_areAllNamed() {
        assertThatThrownBy(() -> baslat("--spring.profiles.active=prod", "--JWT_SECRET=  "))
                .hasMessageContaining("DB_URL")
                .hasMessageContaining("DB_USERNAME")
                .hasMessageContaining("DB_PASSWORD")
                .hasMessageContaining("JWT_SECRET");
    }

    @Test
    void devAndProdTogether_refuseToStart() {
        assertThatThrownBy(() -> baslat("--spring.profiles.active=dev,prod"))
                .hasMessageContaining("dev")
                .hasMessageContaining("prod")
                .hasMessageContaining("birlikte");
    }

    /**
     * İçinde "${" olan değer Spring'de çözülemez ve çözücünün hatası değerin tamamını yazar. Hiçbir profilde
     * değer ne hata zincirinde ne de çıktıda görünmelidir.
     */
    @ParameterizedTest
    @CsvSource({
            "prod, DB_URL", "prod, DB_USERNAME", "prod, DB_PASSWORD", "prod, JWT_SECRET",
            "'', DB_URL", "'', DB_PASSWORD", "'', JWT_SECRET", "'', SEED_ADMIN_PASSWORD",
            "dev, SEED_AYSE_PASSWORD"})
    void valueWithPlaceholderSyntax_isRefusedWithoutBeingPrinted(String profil, String degisken) {
        // Adres kapalı bir porttur: açılış ilerlese bile hiçbir veritabanına bağlanmaz.
        Map<String, String> degerler = new LinkedHashMap<>(Map.of(
                "DB_URL", "jdbc:mysql://127.0.0.1:1/yok",
                "DB_USERNAME", "kullanici",
                "DB_PASSWORD", "parola",
                "JWT_SECRET", "yer-tutucu-testinin-anahtari-0123456789"));
        degerler.put(degisken, "GIZLIBAS${zz}GIZLISON-0123456789-0123456789");
        List<String> secenekler = new ArrayList<>(List.of("--server.port=0"));
        if (!profil.isEmpty()) {
            secenekler.add("--spring.profiles.active=" + profil);
        }
        degerler.forEach((ad, deger) -> secenekler.add("--" + ad + "=" + deger));

        var cikti = new ByteArrayOutputStream();
        Throwable hata = ciktiyiYakala(cikti, () -> catchThrowable(
                () -> baslatici(RoomMatesApplication.class).run(secenekler.toArray(String[]::new)).close()));

        assertThat(hata).isNotNull();
        for (Throwable neden = hata; neden != null; neden = neden.getCause()) {
            assertThat(String.valueOf(neden)).doesNotContain("GIZLI");
        }
        assertThat(cikti.toString(StandardCharsets.UTF_8)).contains(degisken).doesNotContain("GIZLI");
        assertThat(hata).hasMessageContaining(degisken).hasMessageContaining("${");
    }

    /** Çıktı yalnız belleğe gider; beklenen hataların yığın izleri test çıktısını doldurmaz. */
    private static Throwable ciktiyiYakala(ByteArrayOutputStream hedef, Supplier<Throwable> is) {
        PrintStream cikti = System.out;
        PrintStream hataCiktisi = System.err;
        try (PrintStream yakalayan = new PrintStream(hedef, true, StandardCharsets.UTF_8)) {
            System.setOut(yakalayan);
            System.setErr(yakalayan);
            return is.get();
        } finally {
            System.setOut(cikti);
            System.setErr(hataCiktisi);
        }
    }

    private static MockMvcTester mvc(ApplicationContext baglam) {
        return baglam.getBean(MockMvcTester.class);
    }

    private static String donenKimlik(ApplicationContext baglam, String gonderilen) {
        return mvc(baglam).get().uri("/actuator/health").header(BASLIK, gonderilen).exchange()
                .getResponse().getHeader(BASLIK);
    }

    private static Map<String, Object> govde(MvcTestResult cevap) {
        return JsonPath.read(new String(cevap.getResponse().getContentAsByteArray(), StandardCharsets.UTF_8), "$");
    }

    private static UserSeeder seeder(ApplicationContext baglam, String adminParolasi) {
        return new UserSeeder(baglam.getBean(UserService.class), baglam.getBean(Validator.class), adminParolasi,
                "", "", "");
    }

    /** Ortam değişkenleri çıkarılır: testi çalıştıran kabuktaki JWT_SECRET veya DB_* sonucu değiştirmesin. */
    private static StandardEnvironment ortamDegiskensiz() {
        var ortam = new StandardEnvironment();
        ortam.getPropertySources().remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
        return ortam;
    }

    /** Uygulamayı açmayı dener; bu testlerin hepsinde açılış başarısız olmalıdır. */
    private static void baslat(String... secenekler) {
        // Beklenen hatanın uyarısı ve yığın izi test çıktısını doldurmasın.
        baslatici(RoomMatesApplication.class)
                .run(ekle(secenekler, "--server.port=0",
                        "--logging.level.org.springframework.boot.SpringApplication=off",
                        "--logging.level.org.springframework.boot.web.server.servlet.context=off"))
                .close();
    }

    /** Yalnız yapılandırma dosyalarını okur; uygulama bean'leri kurulmaz. */
    private static Environment yukle(String... secenekler) {
        try (var baglam = baslatici(Bos.class).web(WebApplicationType.NONE).run(secenekler)) {
            return baglam.getEnvironment();
        }
    }

    private static SpringApplicationBuilder baslatici(Class<?> kaynak) {
        return new SpringApplicationBuilder(kaynak).environment(ortamDegiskensiz())
                .bannerMode(Banner.Mode.OFF).logStartupInfo(false);
    }

    private static String[] ekle(String[] secenekler, String... digerleri) {
        return Stream.concat(Arrays.stream(secenekler), Arrays.stream(digerleri)).toArray(String[]::new);
    }

    static class Bos {
    }
}
