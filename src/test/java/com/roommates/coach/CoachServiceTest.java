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
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.stream.IntStream;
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
            new KnowledgeSection("koleksiyonlar", "Java Koleksiyonları", "HashMap", InterviewCategory.TECHNICAL, "bir"),
            new KnowledgeSection("koleksiyonlar", "Java Koleksiyonları", "HashMap", InterviewCategory.TECHNICAL, "iki"),
            new KnowledgeSection("test", "Yazılım Testi", "Mock", InterviewCategory.TECHNICAL, "üç"));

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

    @Test
    void sources_areTheHeadingsOfTheNumberedSections() {
        model.answers(FakeCoachModel.answer(3, 1, 3));

        CoachSuggestionResponse oneri = oner(Duration.ofSeconds(10));

        assertThat(oneri.sources()).containsExactly(new Source("test", "Yazılım Testi", "Mock"),
                new Source("koleksiyonlar", "Java Koleksiyonları", "HashMap"));
        assertThat(oneri.notice()).isNotBlank();
    }

    /** Uzun bir bölümün iki dilimi aynı başlığı taşır; kullanıcıya bir kez gösterilir. */
    @Test
    void sources_twoPartsOfOneSectionAreShownOnce() {
        model.answers(FakeCoachModel.answer(1, 2));

        assertThat(oner(Duration.ofSeconds(10)).sources()).hasSize(1);
    }

    static Stream<Arguments> kullanilamazCevaplar() {
        List<String> maddeler = List.of("a", "b", "c");
        return Stream.of(
                Arguments.of("okunamayan JSON", cevap(null, null, null, null)),
                Arguments.of("soru boş", cevap(" ", maddeler, "d?", List.of(1))),
                Arguments.of("devam sorusu boş", cevap("s?", maddeler, "", List.of(1))),
                Arguments.of("devam sorusu yok", cevap("s?", maddeler, null, List.of(1))),
                Arguments.of("soruda soru işareti yok", cevap("s", maddeler, "d?", List.of(1))),
                Arguments.of("devam sorusu modelin kendi kendine konuşması", cevap("s?", maddeler,
                        "Kullanıcı bir soru sordu; koşulu belirtmek önemli.", List.of(1))),
                Arguments.of("devam sorusu ilk soruyla aynı", cevap("Neden?", maddeler, " neden? ", List.of(1))),
                Arguments.of("yinelenen madde", cevap("s?", List.of("Kova", "b", " kOVA "), "d?", List.of(1))),
                Arguments.of("iki madde", cevap("s?", List.of("a", "b"), "d?", List.of(1))),
                Arguments.of("yedi madde", cevap("s?", farkliMaddeler(7), "d?", List.of(1))),
                Arguments.of("boş madde", cevap("s?", List.of("a", " ", "c"), "d?", List.of(1))),
                Arguments.of("null madde", cevap("s?", Arrays.asList("a", null, "c"), "d?", List.of(1))),
                Arguments.of("kaynak yok", cevap("s?", maddeler, "d?", List.of())),
                Arguments.of("kaynak null", cevap("s?", maddeler, "d?", Collections.singletonList(null))),
                Arguments.of("kaynak 0", cevap("s?", maddeler, "d?", List.of(0))),
                Arguments.of("kaynaklardan biri uydurma", cevap("s?", maddeler, "d?", List.of(1, 4))));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("kullanilamazCevaplar")
    void unusableAnswer_isAskedForOnceMore(String ad, CoachModelResult kotu) {
        model.answers(kotu, FakeCoachModel.answer(1));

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
    void sixPoints_areAccepted() {
        model.answers(cevap("s?", farkliMaddeler(6), "d?", List.of(1)));

        assertThat(oner(Duration.ofSeconds(10)).expectedPoints()).hasSize(6);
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
                return cevap(null, null, null, null);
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
        model.answers(cevap(null, null, null, null), FakeCoachModel.answer(1));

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

    private static List<String> farkliMaddeler(int adet) {
        return IntStream.range(0, adet).mapToObj(i -> "madde " + i).toList();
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
    private static CoachModelResult cevap(String soru, List<String> maddeler, String devam, List<Integer> kaynaklar) {
        return new CoachModelResult(soru, maddeler, devam, kaynaklar, 10, 5);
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
