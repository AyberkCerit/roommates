package com.roommates.coach;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.http.HttpMethod.DELETE;
import static org.springframework.http.HttpMethod.GET;
import static org.springframework.http.HttpMethod.PATCH;
import static org.springframework.http.HttpMethod.POST;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.roommates.coach.CoachTestBeans.TestClock;
import com.roommates.common.error.CoachUnavailableException;
import com.roommates.interview.InterviewStatus;
import com.roommates.room.RoomRole;
import com.roommates.room.RoomType;
import com.roommates.room.RoomVisibility;
import com.roommates.support.AbstractIT;
import com.roommates.support.CapturedLogs;
import com.roommates.support.TestUsers.TestUser;
import com.roommates.user.UserRepository;

/** Koç uç noktası: yetki, günlük sınır ve kayıt. Model sahtedir; gerçek istemci {@link OllamaCoachIT}'tedir. */
@Import(CoachTestBeans.class)
@TestPropertySource(properties = "roommates.coach.index-file=target/coach/test-notes-index.json")
class CoachIT extends AbstractIT {
    private static final String GOVDE = "{\"level\": \"INTERMEDIATE\"}";
    private static final Instant BUGUN = Instant.parse("2026-11-10T12:00:00Z");
    private static final int SINIR = 20;

    private FakeCoachModel model;
    private TestClock saat;
    private JdbcTemplate veritabani;
    private TransactionTemplate islem;
    private UserRepository kullaniciDeposu;

    private TestUser mulakatci;
    private TestUser aday;
    private Long oda;

    @TestConfiguration(proxyBeanMethods = false)
    static class SahteModel {
        @Bean
        @Primary
        FakeCoachModel fakeCoachModel() {
            return new FakeCoachModel();
        }
    }

    @BeforeEach
    void hazirla(ApplicationContext baglam) {
        model = baglam.getBean(FakeCoachModel.class);
        model.reset();
        saat = baglam.getBean(TestClock.class);
        saat.set(BUGUN);
        veritabani = new JdbcTemplate(baglam.getBean(DataSource.class));
        islem = new TransactionTemplate(baglam.getBean(PlatformTransactionManager.class));
        kullaniciDeposu = baglam.getBean(UserRepository.class);
        kisileriKur();
    }

    private void kisileriKur() {
        mulakatci = users.create();
        aday = users.create();
        oda = rooms.create(mulakatci, RoomType.INTERVIEW, RoomVisibility.PUBLIC, 5);
        rooms.addMember(oda, aday, RoomRole.MEMBER);
    }

    @Test
    void suggestion_ok() {
        // İlk bölüm aramanın en yakın sonucudur.
        MvcTestResult cevap = iste(mulakatci, oturum("HashMap"), GOVDE);

        assertThat(cevap).hasStatus(HttpStatus.OK);
        assertThat((String) read(cevap, "$.question")).isEqualTo("HashMap çakışmayı nasıl çözer?");
        // Maddeler notun kendi cümleleridir; tırnaklar da olduğu gibi kalır.
        assertThat((List<String>) read(cevap, "$.expectedPoints")).containsExactly(
                "HashMap, anahtarın hashCode değeriyle bir kova seçer ve aynı kovadaki girdileri equals ile ayırır.",
                "Dizi dolunca kova sayısı iki katına çıkar.",
                "`sayilar.get(\"ad\")` anahtar yoksa null döndürür.");
        assertThat((String) read(cevap, "$.followUp")).isEqualTo("Peki ya hashCode sabitse?");
        assertThat((List<Map<String, String>>) read(cevap, "$.sources")).containsExactly(Map.of(
                "docId", "koleksiyonlar", "title", "Java Koleksiyonları", "section", "HashMap nasıl çalışır"));
        assertThat((String) read(cevap, "$.notice")).contains("yapay zekâ", "hatalı olabilir");

        Map<String, Object> satir = tekCagri(mulakatci);
        assertThat(satir).containsEntry("outcome", "OK").containsEntry("prompt_tokens", 100)
                .containsEntry("completion_tokens", 40);
        assertThat((Long) satir.get("duration_ms")).isNotNegative();
        assertThat(veritabani.queryForObject("SELECT created_at = '2026-11-10 12:00:00' FROM ai_calls WHERE id = ?",
                Boolean.class, satir.get("id"))).isTrue();
    }

    @Test
    void suggestion_byCandidate() {
        reddedilir(aday, oturum("HashMap"), HttpStatus.FORBIDDEN);
    }

    @Test
    void suggestion_byOutsider() {
        TestUser ucuncuUye = users.create();
        rooms.addMember(oda, ucuncuUye, RoomRole.MODERATOR);
        Long oturum = oturum("HashMap");

        for (TestUser baskasi : List.of(users.create(), users.admin(), ucuncuUye)) {
            reddedilir(baskasi, oturum, HttpStatus.FORBIDDEN);
        }
    }

    @Test
    void suggestion_byInterviewerWhoWasRemovedFromTheRoom() {
        Long oturum = oturum("HashMap");
        rooms.removeMember(oda, mulakatci);

        reddedilir(mulakatci, oturum, HttpStatus.FORBIDDEN);
    }

    /** Mülakatçılık el değiştirince hak da değişir. */
    @Test
    void suggestion_followsTheCurrentInterviewer() {
        Long oturum = oturum("HashMap");
        assertThat(send(PATCH, mulakatci, "/api/interview-sessions/" + oturum,
                "{\"interviewerId\": " + aday.id() + ", \"candidateId\": " + mulakatci.id() + "}"))
                .hasStatus(HttpStatus.OK);

        reddedilir(mulakatci, oturum, HttpStatus.FORBIDDEN);
        assertThat(iste(aday, oturum, GOVDE)).hasStatus(HttpStatus.OK);
    }

    @ParameterizedTest
    @CsvSource({"SCHEDULED, 200, 403", "ROUND_1, 200, 403", "ROUND_2, 403, 200", "COMPLETED, 403, 403"})
    void suggestion_followsTheRound(InterviewStatus durum, int mulakatciya, int adaya) {
        Long oturum = oturum("HashMap");
        ilerlet(oturum, durum);

        assertThat(iste(mulakatci, oturum, GOVDE)).hasStatus(mulakatciya);
        assertThat(iste(aday, oturum, GOVDE)).hasStatus(adaya);
    }

    /** Tur, model çalışırken değişirse öneri verilmez: eski mülakatçı artık beklenen cevabı görmemeli (D14). */
    @ParameterizedTest
    @CsvSource({"SCHEDULED, ROUND_1, 200", "ROUND_1, ROUND_2, 403", "ROUND_2, COMPLETED, 403"})
    void suggestion_whenTheRoundChangesWhileTheModelWorks(InterviewStatus once, InterviewStatus sonra, int beklenen)
            throws Exception {
        Long oturum = oturum("HashMap");
        ilerlet(oturum, once);
        TestUser soran = once == InterviewStatus.ROUND_2 ? aday : mulakatci;
        MvcTestResult cevap = modelCalisirken(soran, oturum, () -> ilerlet(oturum, sonra));

        assertThat(cevap).hasStatus(beklenen);
        if (beklenen == 403) {
            assertThat(cevap).bodyText().doesNotContain("expectedPoints", "kova");
        }
        // Model çağrısı başarılıdır; verilmeyen öneri de haktan düşer (YZ-07).
        assertThat(tekCagri(soran)).containsEntry("outcome", "OK");
    }

    /** Model çalışırken odadan çıkarılan ya da oturumu silinen kişi önerinin hiçbir parçasını görmez. */
    @ParameterizedTest
    @CsvSource({"REMOVED, 403", "DELETED, 404"})
    void suggestion_whenTheAccessEndsWhileTheModelWorks(String degisiklik, int beklenen) throws Exception {
        Long oturum = oturum("HashMap");

        MvcTestResult cevap = modelCalisirken(mulakatci, oturum, () -> {
            if (degisiklik.equals("REMOVED")) {
                rooms.removeMember(oda, mulakatci);
            } else {
                assertThat(send(DELETE, aday, "/api/interview-sessions/" + oturum, null))
                        .hasStatus(HttpStatus.NO_CONTENT);
            }
        });

        assertThat(cevap).hasStatus(beklenen);
        assertThat(cevap).bodyText().doesNotContain("expectedPoints", "followUp", "sources", "kova", "hashCode");
    }

    /** Yoksa iki kişi her çağrıda rol değiştirerek modeli sınırsız kullanırdı. */
    @Test
    void limit_isUsedUpByRefusedSuggestions() throws Exception {
        Long oturum = oturum("HashMap");
        cagriEkle(mulakatci, "OK", BUGUN, SINIR - 1);

        MvcTestResult reddedilen = modelCalisirken(mulakatci, oturum, () -> ilerlet(oturum, InterviewStatus.ROUND_2));

        assertThat(reddedilen).hasStatus(HttpStatus.FORBIDDEN);
        assertThat(iste(mulakatci, oturum("HashMap"), GOVDE)).hasStatus(HttpStatus.TOO_MANY_REQUESTS);
    }

    /** İstek modelde beklerken {@code arada} çalışır. */
    private MvcTestResult modelCalisirken(TestUser soran, Long oturum, Runnable arada) throws Exception {
        CountDownLatch modelde = new CountDownLatch(1);
        CountDownLatch birak = new CountDownLatch(1);
        model.behaves(istem -> {
            modelde.countDown();
            bekle(birak);
            return FakeCoachModel.answer(1, 2, 3);
        });

        var suren = CompletableFuture.supplyAsync(() -> iste(soran, oturum, GOVDE));
        bekle(modelde);
        try {
            arada.run();
        } finally {
            birak.countDown();
        }
        return suren.get(30, TimeUnit.SECONDS);
    }

    /** Oturumu istenen duruma kadar, her adımı o turun mülakatçısıyla ilerletir. */
    private void ilerlet(Long oturum, InterviewStatus hedef) {
        int simdiki = InterviewStatus.valueOf(read(send(GET, mulakatci, "/api/interview-sessions/" + oturum, null),
                "$.status")).ordinal();
        for (InterviewStatus durum : InterviewStatus.values()) {
            if (durum.ordinal() <= simdiki || durum.ordinal() > hedef.ordinal()) {
                continue;
            }
            TestUser ilerleten = durum == InterviewStatus.COMPLETED ? aday : mulakatci;
            MvcTestResult cevap = send(PATCH, ilerleten, "/api/interview-sessions/" + oturum,
                    "{\"status\": \"" + durum + "\"}");
            assertThat(cevap).hasStatus(HttpStatus.OK);
        }
    }

    @Test
    void suggestion_missingInterview() {
        reddedilir(mulakatci, 999_999_999L, HttpStatus.NOT_FOUND);
    }

    @Test
    void suggestion_withoutLogin() {
        assertThat(mvc.post().uri(yol(oturum("HashMap"))).contentType("application/json").content(GOVDE))
                .hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "{\"focus\": \"çakışma\"}|level",
            "{\"level\": null}|level"})
    void request_needsALevel(String govde, String alan) {
        MvcTestResult cevap = iste(mulakatci, oturum("HashMap"), govde);

        assertThat(cevap).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(cevap).bodyJson().extractingPath("$.fieldErrors[*].field").asArray().containsExactly(alan);
        assertThat(iste(mulakatci, oturum("HashMap"), "{\"level\": \"KRAL\"}")).hasStatus(HttpStatus.BAD_REQUEST);
    }

    @Test
    void request_focusHasAtMost300Characters() {
        Long oturum = oturum("HashMap");
        String sinirda = "hashmap ".repeat(38).substring(0, 300);

        assertThat(iste(mulakatci, oturum, "{\"level\": \"BEGINNER\", \"focus\": \"" + sinirda + "\"}"))
                .hasStatus(HttpStatus.OK);
        MvcTestResult uzun = iste(mulakatci, oturum, "{\"level\": \"BEGINNER\", \"focus\": \"" + sinirda + "x\"}");
        assertThat(uzun).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(uzun).bodyJson().extractingPath("$.fieldErrors[*].field").asArray().containsExactly("focus");
        assertThat(iste(mulakatci, oturum, "{\"level\": \"BEGINNER\", \"focus\": \"  \"}")).hasStatus(HttpStatus.OK);
    }

    // Arama konu ile odağın birlikte yapılır: reddin nedeni yalnız odak olabilir, mesaj onu da söyler.
    @Test
    void suggestion_offTopicFocus_isNamedInTheMessage() {
        MvcTestResult odakli = iste(mulakatci, oturum("sualtı kaynakçılığı"),
                "{\"level\": \"BEGINNER\", \"focus\": \"derin dalış\"}");
        MvcTestResult odaksiz = iste(mulakatci, oturum("sualtı kaynakçılığı"), GOVDE);

        assertThat((String) read(odakli, "$.message")).contains("odak", "bilgi notlarında yok");
        assertThat((String) read(odaksiz, "$.message")).contains("bilgi notlarında yok").doesNotContain("odak");
    }

    @Test
    void suggestion_unknownTopic() {
        MvcTestResult cevap = iste(mulakatci, oturum("sualtı kaynakçılığı"), GOVDE);

        assertThat(cevap).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat((String) read(cevap, "$.message")).contains("bilgi notlarında yok");
        assertThat(model.prompts()).isEmpty();
        assertThat(tekCagri(mulakatci)).containsEntry("outcome", "NO_SOURCE").containsEntry("duration_ms", 0L)
                .containsEntry("prompt_tokens", null);
    }

    @Test
    void suggestion_inventedStatement() {
        model.answers(FakeCoachModel.answer(1, 2, 99));

        // Beklenen uyarı konsola düşmez.
        try (var _ = new CapturedLogs("com.roommates")) {
            assertThat(iste(mulakatci, oturum("HashMap"), GOVDE)).hasStatus(HttpStatus.SERVICE_UNAVAILABLE);
        }
        assertThat(model.prompts()).hasSize(2);
        assertThat(tekCagri(mulakatci)).containsEntry("outcome", "FAILED").containsEntry("prompt_tokens", 200)
                .containsEntry("completion_tokens", 80);
    }

    @Test
    void suggestion_limit() {
        // Günün son anı; ertesi gün bir mikrosaniye sonradır. Token'lar da bu saatle verilir.
        saat.set(Instant.parse("2026-11-10T23:59:59.999999Z"));
        kisileriKur();
        Long oturum = oturum("HashMap");
        for (int i = 0; i < SINIR; i++) {
            assertThat(iste(mulakatci, oturum, GOVDE)).hasStatus(HttpStatus.OK);
        }

        MvcTestResult fazla = iste(mulakatci, oturum, GOVDE);
        assertThat(fazla).hasStatus(HttpStatus.TOO_MANY_REQUESTS);
        assertThat((Integer) read(fazla, "$.status")).isEqualTo(429);
        assertThat((String) read(fazla, "$.error")).isEqualTo("Too Many Requests");
        assertThat((String) read(fazla, "$.message")).contains("20");
        assertThat((String) read(fazla, "$.path")).isEqualTo(yol(oturum));
        assertThat(model.prompts()).hasSize(SINIR);
        assertThat(cagrilar(mulakatci)).hasSize(SINIR);

        saat.set(Instant.parse("2026-11-11T00:00:00Z"));
        assertThat(iste(mulakatci, oturum, GOVDE)).hasStatus(HttpStatus.OK);
    }

    /**
     * Kilit, MySQL iki isteğin kilit sorgusunu da beklettiğini gösterene kadar bırakılmaz (kullanıcı kendi
     * iş parçacıklarını ek yetki olmadan görür). Sayım kilitten önce yapılsa ya da anlık görüntü
     * önceden alınmış olsa ikincisi, birincinin satırını görmez ve sınır aşılırdı.
     */
    @Test
    void limit_twoSimultaneousRequestsForTheLastRight() throws Exception {
        Long oturum = oturum("HashMap");
        cagriEkle(mulakatci, "OK", BUGUN, SINIR - 1);

        List<CompletableFuture<MvcTestResult>> istekler = islem.execute(durum -> {
            kullaniciDeposu.findByIdForUpdate(mulakatci.id());
            var baslayanlar = List.of(
                    CompletableFuture.supplyAsync(() -> iste(mulakatci, oturum, GOVDE)),
                    CompletableFuture.supplyAsync(() -> iste(mulakatci, oturum, GOVDE)));
            // Kilit bizdeyken sorgu ancak bekliyorsa listede kalır.
            await().atMost(Duration.ofSeconds(10)).pollInSameThread().until(() -> bekleyenKilitSorgusu() == 2);
            return baslayanlar;
        });

        assertThat(List.of(istekler.get(0).get(30, TimeUnit.SECONDS).getResponse().getStatus(),
                istekler.get(1).get(30, TimeUnit.SECONDS).getResponse().getStatus()))
                .containsExactlyInAnyOrder(200, 429);
        assertThat(model.prompts()).hasSize(1);
        assertThat(cagrilar(mulakatci)).hasSize(SINIR);
    }

    /** Süren istek de hakkı kullanır; yoksa modeli bekleyen istekler sınırsız çoğalırdı. */
    @Test
    void limit_countsTheRequestThatIsStillRunning() throws Exception {
        Long oturum = oturum("HashMap");
        cagriEkle(mulakatci, "OK", BUGUN, SINIR - 1);
        CountDownLatch modelde = new CountDownLatch(1);
        CountDownLatch birak = new CountDownLatch(1);
        model.behaves(istem -> {
            modelde.countDown();
            bekle(birak);
            return FakeCoachModel.answer(1, 2, 3);
        });

        var suren = CompletableFuture.supplyAsync(() -> iste(mulakatci, oturum, GOVDE));
        bekle(modelde);
        try {
            assertThat(cagrilar(mulakatci)).filteredOn("outcome", "PENDING").hasSize(1);
            assertThat(iste(mulakatci, oturum, GOVDE)).hasStatus(HttpStatus.TOO_MANY_REQUESTS);
        } finally {
            birak.countDown();
        }

        assertThat(suren.get(30, TimeUnit.SECONDS)).hasStatus(HttpStatus.OK);
        assertThat(cagrilar(mulakatci)).noneMatch(satir -> "PENDING".equals(satir.get("outcome")));
    }

    @Test
    void limit_ignoresFailuresOtherDaysAndOtherUsers() {
        Long oturum = oturum("HashMap");
        cagriEkle(mulakatci, "FAILED", BUGUN, SINIR);
        cagriEkle(mulakatci, "NO_SOURCE", BUGUN, SINIR);
        cagriEkle(mulakatci, "OK", Instant.parse("2026-11-09T23:59:59.999999Z"), SINIR);
        cagriEkle(mulakatci, "OK", Instant.parse("2026-11-11T00:00:00Z"), SINIR);
        cagriEkle(aday, "OK", BUGUN, SINIR);
        cagriEkle(mulakatci, "OK", Instant.parse("2026-11-10T00:00:00Z"), SINIR - 1);

        assertThat(iste(mulakatci, oturum, GOVDE)).hasStatus(HttpStatus.OK);
        assertThat(iste(mulakatci, oturum, GOVDE)).hasStatus(HttpStatus.TOO_MANY_REQUESTS);
    }

    /**
     * Süren istek süre sınırı (60 sn) ve 60 sn payından uzun yaşamaz. Daha eski bir PENDING satır ölen bir sunucudan
     * kalmıştır ve haktan düşmez.
     */
    @Test
    void limit_forgetsThePendingCallOfAKilledServer() {
        Long oturum = oturum("HashMap");
        cagriEkle(mulakatci, "OK", BUGUN, SINIR - 1);
        cagriEkle(mulakatci, "PENDING", BUGUN.minusSeconds(120), 1);
        assertThat(iste(mulakatci, oturum, GOVDE)).hasStatus(HttpStatus.OK);

        kisileriKur();
        oturum = oturum("HashMap");
        cagriEkle(mulakatci, "OK", BUGUN, SINIR - 1);
        cagriEkle(mulakatci, "PENDING", BUGUN.minusSeconds(120).plusNanos(1000), 1);
        assertThat(iste(mulakatci, oturum, GOVDE)).hasStatus(HttpStatus.TOO_MANY_REQUESTS);
    }

    /** Temizlikten sonra boş kalan konu notlarda yoktur; arama rastgele bölüm döndürmesin. */
    @Test
    void suggestion_invisibleTopic() {
        MvcTestResult cevap = iste(mulakatci, oturum("\u200B\u2060"), "{\"level\": \"BEGINNER\", \"focus\": \"hashmap\"}");

        assertThat(cevap).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat((String) read(cevap, "$.message")).contains("bilgi notlarında yok");
        assertThat(model.prompts()).isEmpty();
        assertThat(tekCagri(mulakatci)).containsEntry("outcome", "NO_SOURCE");
    }

    @Test
    void suggestion_modelDown() {
        AtomicReference<MvcTestResult> odaListesi = new AtomicReference<>();
        model.behaves(istem -> {
            odaListesi.set(send(GET, aday, "/api/rooms", null));
            throw new CoachUnavailableException(new IllegalStateException("sunucunun cevabı"));
        });

        try (var gunluk = new CapturedLogs("com.roommates")) {
            MvcTestResult cevap = iste(mulakatci, oturum("HashMap"), GOVDE);

            assertThat(cevap).hasStatus(HttpStatus.SERVICE_UNAVAILABLE);
            assertThat((String) read(cevap, "$.message")).isEqualTo("Mülakat koçu şu anda kullanılamıyor.");
            assertThat((String) read(cevap, "$.error")).isEqualTo("Service Unavailable");
            assertThat((String) read(cevap, "$.timestamp")).isEqualTo("2026-11-10T12:00:00Z");
            assertThat(cevap).bodyText().doesNotContain("sunucunun cevabı");
            // Neden yalnız sınıf adıyla günlüğe geçer.
            assertThat(gunluk.messages()).anyMatch(satir -> satir.contains("IllegalStateException"))
                    .noneMatch(satir -> satir.contains("sunucunun cevabı"));
        }
        assertThat(odaListesi.get()).hasStatus(HttpStatus.OK);
        assertThat(tekCagri(mulakatci)).containsEntry("outcome", "FAILED");
    }

    @Test
    void unexpectedFailure_doesNotLeaveTheCallPending() {
        model.behaves(istem -> {
            throw new IllegalStateException("beklenmeyen");
        });

        try (var _ = new CapturedLogs("com.roommates")) {
            assertThat(iste(mulakatci, oturum("HashMap"), GOVDE)).hasStatus(HttpStatus.INTERNAL_SERVER_ERROR);
        }
        assertThat(tekCagri(mulakatci)).containsEntry("outcome", "FAILED");
    }

    /** Sunucu kapanırken istek iş parçacığı kesilir; satır yine de sonuçlanır. */
    @Test
    void interruptedRequest_doesNotLeaveTheCallPending() throws Exception {
        Long oturum = oturum("HashMap");
        CountDownLatch modelde = new CountDownLatch(1);
        model.behaves(istem -> {
            modelde.countDown();
            bekle(new CountDownLatch(1));
            return null;
        });

        try (var _ = new CapturedLogs("com.roommates")) {
            Thread istek = Thread.ofPlatform().start(() -> iste(mulakatci, oturum, GOVDE));
            bekle(modelde);
            istek.interrupt();
            istek.join();
        }

        assertThat(tekCagri(mulakatci)).containsEntry("outcome", "FAILED");
    }

    /** Hesap, model çalışırken silinirse satır da gider; bu bir hata değildir. */
    @Test
    void suggestion_whoseRowDisappearedMeanwhile_isStillAnswered() {
        model.behaves(istem -> {
            assertThat(veritabani.update("DELETE FROM ai_calls WHERE user_id = ?", mulakatci.id())).isEqualTo(1);
            return FakeCoachModel.answer(1, 2, 3);
        });

        assertThat(iste(mulakatci, oturum("HashMap"), GOVDE)).hasStatus(HttpStatus.OK);
        assertThat(cagrilar(mulakatci)).isEmpty();
    }

    @Test
    void account_withCalls_canBeDeleted() {
        TestUser giden = users.create();
        cagriEkle(giden, "OK", BUGUN, 2);

        assertThat(send(DELETE, users.admin(), "/api/users/" + giden.id(), null)).hasStatus(HttpStatus.NO_CONTENT);

        assertThat(cagrilar(giden)).isEmpty();
    }

    /** YZ-06. Kullanıcı kendi adresini konuya ve odağa yazsa bile modele gitmez. */
    @Test
    void prompt_containsNoPersonalData() {
        Long oturum = oturum("HashMap, " + mulakatci.username() + "@example.com");

        assertThat(iste(mulakatci, oturum, "{\"level\": \"ADVANCED\", \"focus\": \"hashmap için "
                + aday.username().toUpperCase() + "@Example.Com adresine yaz\"}")).hasStatus(HttpStatus.OK);

        CoachPrompt istem = model.prompts().getFirst();
        assertThat(istem.topic()).isEqualTo("HashMap, [e-posta]");
        assertThat(istem.focus()).isEqualTo("hashmap için [e-posta] adresine yaz");
        assertThat(istem.toString()).doesNotContainIgnoringCase(mulakatci.username())
                .doesNotContainIgnoringCase(aday.username()).doesNotContainIgnoringCase("example.com");
    }

    @ParameterizedTest
    @ValueSource(strings = {"TECHNICAL", "BEHAVIORAL"})
    void prompt_hasOnlySectionsOfTheCategory(String kategori) {
        assertThat(iste(mulakatci, oturum("ekip", kategori), GOVDE)).hasStatus(HttpStatus.OK);

        assertThat(model.prompts().getFirst().sections()).isNotEmpty()
                .allMatch(parca -> parca.category().name().equals(kategori));
    }

    private int bekleyenKilitSorgusu() {
        return veritabani.queryForObject("SELECT COUNT(*) FROM information_schema.processlist "
                + "WHERE db = DATABASE() AND id <> CONNECTION_ID() AND info LIKE '%from users%for update%'",
                Integer.class);
    }

    private void reddedilir(TestUser kisi, Long oturum, HttpStatus durum) {
        assertThat(iste(kisi, oturum, GOVDE)).hasStatus(durum);
        assertThat(model.prompts()).isEmpty();
        assertThat(cagrilar(kisi)).isEmpty();
    }

    private Long oturum(String konu) {
        return oturum(konu, "TECHNICAL");
    }

    private Long oturum(String konu, String kategori) {
        MvcTestResult yeni = send(POST, mulakatci, "/api/interview-sessions", "{\"roomId\": " + oda
                + ", \"interviewerId\": " + mulakatci.id() + ", \"candidateId\": " + aday.id() + ", \"topic\": \""
                + konu + "\", \"category\": \"" + kategori + "\", \"scheduledAt\": \"2027-01-10T10:00:00Z\"}");
        assertThat(yeni).hasStatus(HttpStatus.CREATED);
        Integer id = read(yeni, "$.id");
        return id.longValue();
    }

    private MvcTestResult iste(TestUser kisi, Long oturum, String govde) {
        return send(POST, kisi, yol(oturum), govde);
    }

    private static String yol(Long oturum) {
        return "/api/interview-sessions/" + oturum + "/coach-suggestions";
    }

    private void cagriEkle(TestUser kisi, String sonuc, Instant an, int adet) {
        for (int i = 0; i < adet; i++) {
            veritabani.update("INSERT INTO ai_calls (user_id, created_at, outcome) VALUES (?, ?, ?)", kisi.id(),
                    an.toString().replace("T", " ").replace("Z", ""), sonuc);
        }
    }

    private Map<String, Object> tekCagri(TestUser kisi) {
        List<Map<String, Object>> satirlar = cagrilar(kisi);
        assertThat(satirlar).hasSize(1);
        return satirlar.getFirst();
    }

    private List<Map<String, Object>> cagrilar(TestUser kisi) {
        return veritabani.queryForList("SELECT * FROM ai_calls WHERE user_id = ? ORDER BY id", kisi.id());
    }

    private static void bekle(CountDownLatch mandal) {
        try {
            assertThat(mandal.await(10, TimeUnit.SECONDS)).isTrue();
        } catch (InterruptedException hata) {
            throw new IllegalStateException(hata);
        }
    }
}
