package com.roommates.coach;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.transaction.PlatformTransactionManager;

import com.roommates.coach.dto.CoachRequest;
import com.roommates.coach.dto.CoachSuggestionResponse;
import com.roommates.coach.dto.CoachSuggestionResponse.Source;
import com.roommates.common.error.CoachUnavailableException;
import com.roommates.interview.InterviewCategory;
import com.roommates.interview.InterviewSession;
import com.roommates.interview.InterviewSessionRepository;
import com.roommates.interview.InterviewStatus;
import com.roommates.room.Room;
import com.roommates.room.RoomAccess;
import com.roommates.support.CapturedLogs;
import com.roommates.user.User;
import com.roommates.user.UserRepository;

/** Cevabın denetimi, ikinci deneme ve süre bütçesi. Yetki, sınır ve veritabanı {@link CoachIT}'tedir. */
@Timeout(value = 20, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class CoachServiceTest {
    private static final Instant SIMDI = Instant.parse("2001-01-01T12:00:00Z");
    private static final long MULAKAT = 4L;
    private static final long MULAKATCI = 2L;
    private static final long CAGRI = 7L;
    private static final CoachRequest ISTEK = new CoachRequest(CoachLevel.BEGINNER, null);
    private static final List<KnowledgeSection> PARCALAR = List.of(
            new KnowledgeSection("koleksiyonlar", "Java Koleksiyonları", "HashMap", InterviewCategory.TECHNICAL,
                    "`put` anahtarın kovasını seçer. Kovadaki anahtarlar `equals` ile ayrılır."),
            new KnowledgeSection("koleksiyonlar", "Java Koleksiyonları", "HashMap", InterviewCategory.TECHNICAL,
                    "- **Ağaç:** Kalabalık kova ağaca çevrilir.\n- Dizi dolunca iki katına çıkar."),
            new KnowledgeSection("test", "Yazılım Testi", "Mock", InterviewCategory.TECHNICAL,
                    "Mock çağrılar üzerinden doğrulama yapar. Bu yüzden sonuca bakmaz. Stub hazır bir cevap verir."));
    /** {@link #PARCALAR}'ın seçilebilir ifadeleri, 1'den başlayan numaralarıyla. */
    private static final List<String> IFADELER = List.of("`put` anahtarın kovasını seçer.",
            "Kovadaki anahtarlar `equals` ile ayrılır.", "Ağaç: Kalabalık kova ağaca çevrilir.",
            "Dizi dolunca iki katına çıkar.", "Mock çağrılar üzerinden doğrulama yapar.",
            "Stub hazır bir cevap verir.");

    private final AiCallRepository cagriDeposu = mock(AiCallRepository.class);
    private final KnowledgeIndex indeks = mock(KnowledgeIndex.class);
    private final FakeCoachModel model = new FakeCoachModel();
    private final InterviewSessionRepository mulakatDeposu = mock(InterviewSessionRepository.class);
    private final UserRepository kullaniciDeposu = mock(UserRepository.class);

    @BeforeEach
    void hazirla() {
        User mulakatci = mock(User.class);
        when(mulakatci.getId()).thenReturn(MULAKATCI);
        Room oda = mock(Room.class);
        when(mulakatDeposu.findById(MULAKAT)).thenReturn(Optional.of(new InterviewSession("HashMap",
                InterviewCategory.TECHNICAL, "Soru?", InterviewStatus.SCHEDULED, SIMDI, oda, mulakatci,
                mock(User.class))));
        when(kullaniciDeposu.findByIdForUpdate(MULAKATCI)).thenReturn(Optional.of(mulakatci));
        AiCall cagri = mock(AiCall.class);
        when(cagri.getId()).thenReturn(CAGRI);
        when(cagriDeposu.save(any())).thenReturn(cagri);
        when(indeks.search(anyString(), any())).thenReturn(PARCALAR);
    }

    /** Numaralar bütün bölümler boyunca sürer; maddeler modelin seçtiği sırada, kaynaklar birer kez gösterilir. */
    @Test
    void points_areTheChosenStatementsAndSourcesTheirSections() {
        model.answers(FakeCoachModel.answer(6, 1, 3));

        CoachSuggestionResponse oneri = oner(Duration.ofSeconds(10));

        assertThat(oneri.expectedPoints()).containsExactly(IFADELER.get(5), IFADELER.get(0), IFADELER.get(2));
        // Uzun bir bölümün iki dilimi aynı başlığı taşır.
        assertThat(oneri.sources()).containsExactly(new Source("test", "Yazılım Testi", "Mock"),
                new Source("koleksiyonlar", "Java Koleksiyonları", "HashMap"));
        assertThat(oneri.question()).isEqualTo("HashMap çakışmayı nasıl çözer?");
        assertThat(oneri.followUp()).isEqualTo("Peki ya hashCode sabitse?");
        assertThat(oneri.notice()).isNotBlank();
    }

    @Test
    void sources_nameOnlyTheSectionsOfTheChosenStatements() {
        model.answers(FakeCoachModel.answer(5, 6, 4));

        assertThat(oner(Duration.ofSeconds(10)).sources()).containsExactly(
                new Source("test", "Yazılım Testi", "Mock"),
                new Source("koleksiyonlar", "Java Koleksiyonları", "HashMap"));
    }

    static Stream<Arguments> kullanilamazCevaplar() {
        List<Integer> uc = List.of(1, 2, 3);
        return Stream.of(
                Arguments.of("okunamayan JSON", cevap(null, null, null)),
                Arguments.of("soru boş", cevap(" ", uc, "d?")),
                Arguments.of("devam sorusu boş", cevap("s?", uc, "")),
                Arguments.of("devam sorusu yok", cevap("s?", uc, null)),
                Arguments.of("soruda soru işareti yok", cevap("s", uc, "d?")),
                Arguments.of("devam sorusu modelin kendi kendine konuşması", cevap("s?", uc,
                        "Kullanıcı bir soru sordu; koşulu belirtmek önemli.")),
                Arguments.of("devam sorusu ilk soruyla aynı", cevap("Neden?", uc, " neden? ")),
                Arguments.of("yinelenen numara", cevap("s?", List.of(1, 2, 3, 2), "d?")),
                Arguments.of("iki madde", cevap("s?", List.of(1, 2), "d?")),
                Arguments.of("altı madde", cevap("s?", List.of(1, 2, 3, 4, 5, 6), "d?")),
                Arguments.of("numara yok", cevap("s?", List.of(), "d?")),
                Arguments.of("null numara", cevap("s?", Arrays.asList(1, null, 3), "d?")),
                Arguments.of("numara 0", cevap("s?", List.of(0, 1, 2), "d?")),
                Arguments.of("numaralardan biri uydurma", cevap("s?", List.of(1, 2, 7), "d?")));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("kullanilamazCevaplar")
    void unusableAnswer_isAskedForOnceMore(String ad, CoachModelResult kotu) {
        model.answers(kotu, FakeCoachModel.answer(1, 2, 3));

        assertThat(oner(Duration.ofSeconds(10)).question()).isEqualTo("HashMap çakışmayı nasıl çözer?");
        assertThat(model.prompts()).hasSize(2);
        // Satırda iki denemenin toplamı durur.
        verify(cagriDeposu).finish(eq(CAGRI), eq(AiCallOutcome.OK), anyLong(), eq(110), eq(45));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("kullanilamazCevaplar")
    void unusableAnswer_twiceIsUnavailable(String ad, CoachModelResult kotu) {
        model.answers(kotu);

        assertThatExceptionOfType(CoachUnavailableException.class).isThrownBy(() -> oner(Duration.ofSeconds(10)));

        assertThat(model.prompts()).hasSize(2);
        verify(cagriDeposu).finish(eq(CAGRI), eq(AiCallOutcome.FAILED), anyLong(), eq(20), eq(10));
    }

    @Test
    void fivePoints_areAccepted() {
        model.answers(FakeCoachModel.answer(6, 5, 4, 3, 2));

        assertThat(oner(Duration.ofSeconds(10)).expectedPoints()).hasSize(5);
    }

    /** Kapalı sunucuya ikinci kez sormak yalnız beklemeyi uzatır. */
    @Test
    void unreachableModel_isNotAskedAgain() {
        model.behaves(istem -> {
            throw new CoachUnavailableException(new IllegalStateException("kapalı"));
        });

        assertThatExceptionOfType(CoachUnavailableException.class).isThrownBy(() -> oner(Duration.ofSeconds(10)));

        assertThat(model.prompts()).hasSize(1);
        verify(cagriDeposu).finish(eq(CAGRI), eq(AiCallOutcome.FAILED), anyLong(), isNull(), isNull());
    }

    @Test
    void unexpectedFailure_leavesPendingToo() {
        var hata = new IllegalStateException("beklenmeyen");
        model.behaves(istem -> {
            throw hata;
        });

        assertThatExceptionOfType(IllegalStateException.class).isThrownBy(() -> oner(Duration.ofSeconds(10)))
                .isSameAs(hata);

        verify(cagriDeposu).finish(eq(CAGRI), eq(AiCallOutcome.FAILED), anyLong(), isNull(), isNull());
    }

    @Test
    void budget_coversTheSearch() {
        when(indeks.search(anyString(), any())).thenAnswer(cagri -> cevapVermeyen());

        assertThatExceptionOfType(CoachUnavailableException.class).isThrownBy(() -> oner(Duration.ofMillis(200)));

        assertThat(model.prompts()).isEmpty();
        verify(cagriDeposu).finish(eq(CAGRI), eq(AiCallOutcome.FAILED), eq(0L), isNull(), isNull());
    }

    /** İki deneme ayrı ayrı değil birlikte sınırlıdır; ilkinin harcadığı süre ikincisinden düşer. */
    @Test
    void budget_isSharedByBothAttempts() {
        model.behaves(istem -> {
            if (model.prompts().size() == 1) {
                return cevap(null, null, null);
            }
            return cevapVermeyen();
        });

        long baslangic = System.nanoTime();
        assertThatExceptionOfType(CoachUnavailableException.class).isThrownBy(() -> oner(Duration.ofSeconds(1)));

        assertThat(Duration.ofNanos(System.nanoTime() - baslangic)).isBetween(Duration.ofSeconds(1),
                Duration.ofSeconds(10));
        assertThat(model.prompts()).hasSize(2);
        // Kesilen denemenin token sayısı bilinmez; ilkininki kaybolmaz.
        verify(cagriDeposu).finish(eq(CAGRI), eq(AiCallOutcome.FAILED), anyLong(), eq(10), eq(5));
    }

    /** YZ-09: her model çağrısı bir satırdır ve içerik taşımaz. */
    @Test
    void everyModelCall_isLoggedOnceWithoutContent() {
        model.answers(cevap(null, null, null), FakeCoachModel.answer(1, 2, 3));

        try (var gunluk = new CapturedLogs("com.roommates.coach")) {
            oner(Duration.ofSeconds(10), new CoachRequest(CoachLevel.ADVANCED, "gizli odak"));

            assertThat(gunluk.messages()).hasSize(2);
            assertThat(gunluk.messages().getFirst()).contains("FAILED", "10", "5");
            assertThat(gunluk.messages().getLast()).contains("OK", "100", "40");
            assertThat(gunluk.messages()).allSatisfy(satir -> assertThat(satir)
                    .containsPattern("\\d+ ms").doesNotContainIgnoringCase("hashmap").doesNotContain("gizli"));
        }
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "  \n"})
    void blankFocus_countsAsAbsent(String odak) {
        oner(Duration.ofSeconds(10), new CoachRequest(CoachLevel.BEGINNER, odak));

        verify(indeks).search("HashMap", InterviewCategory.TECHNICAL);
        assertThat(model.prompts()).singleElement()
                .isEqualTo(new CoachPrompt("HashMap", InterviewCategory.TECHNICAL, CoachLevel.BEGINNER, "", PARCALAR));
    }

    @Test
    void search_usesTopicAndFocus() {
        oner(Duration.ofSeconds(10), new CoachRequest(CoachLevel.BEGINNER, "çakışma"));

        verify(indeks).search("HashMap çakışma", InterviewCategory.TECHNICAL);
    }

    /** Sonucu yazılamayan çağrı hazır cevabı düşürmez; günlüğe yalnız sınıf adı geçer. */
    @Test
    void failedResultWrite_keepsTheAnswer() {
        resultWriteFails();

        try (var gunluk = new CapturedLogs(CoachServiceImpl.class.getName())) {
            assertThat(oner(Duration.ofSeconds(10)).question()).isNotBlank();

            assertThat(gunluk.messages()).filteredOn(satir -> satir.contains("yazılamadı")).singleElement()
                    .asString().contains("IllegalStateException").doesNotContain("gizli");
        }
    }

    @Test
    void failedResultWrite_doesNotHideTheOriginalFailure() {
        resultWriteFails();
        var hata = new IllegalArgumentException("asıl hata");
        model.behaves(istem -> {
            throw hata;
        });

        try (var _ = new CapturedLogs("com.roommates.coach")) {
            assertThatExceptionOfType(IllegalArgumentException.class).isThrownBy(() -> oner(Duration.ofSeconds(10)))
                    .isSameAs(hata);
        }
    }

    private void resultWriteFails() {
        when(cagriDeposu.finish(anyLong(), any(), anyLong(), any(), any()))
                .thenThrow(new IllegalStateException("gizli ayrıntı"));
    }

    private CoachSuggestionResponse oner(Duration sureSiniri) {
        return oner(sureSiniri, ISTEK);
    }

    private CoachSuggestionResponse oner(Duration sureSiniri, CoachRequest istek) {
        return new CoachServiceImpl(mulakatDeposu, kullaniciDeposu, cagriDeposu, mock(RoomAccess.class), indeks, model,
                Clock.fixed(SIMDI, ZoneOffset.UTC), mock(PlatformTransactionManager.class), 20, sureSiniri)
                .suggest(MULAKAT, istek, MULAKATCI);
    }

    /** 10 istem ve 5 cevap token'ı harcamış cevap. */
    private static CoachModelResult cevap(String soru, List<Integer> numaralar, String devam) {
        return new CoachModelResult(soru, numaralar, devam, 10, 5);
    }

    private static <T> T cevapVermeyen() {
        try {
            new CountDownLatch(1).await();
            return null;
        } catch (InterruptedException hata) {
            throw new IllegalStateException(hata);
        }
    }
}
