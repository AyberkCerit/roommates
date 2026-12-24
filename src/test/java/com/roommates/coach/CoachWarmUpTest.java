package com.roommates.coach;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.CountDownLatch;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.ollama.api.OllamaChatOptions;

import com.roommates.common.error.CoachUnavailableException;
import com.roommates.interview.InterviewCategory;
import com.roommates.support.CapturedLogs;

class CoachWarmUpTest {
    private final KnowledgeIndex indeks = mock(KnowledgeIndex.class);
    private final ChatModel model = mock(ChatModel.class);
    private final CoachWarmUp isitma = new CoachWarmUp(indeks, model);

    @Test
    void warmUp_preparesIndexAndLoadsChatModelWithItsOwnOptions() {
        when(model.getOptions()).thenReturn(OllamaChatOptions.builder().model("m").keepAlive("30m").numCtx(4096).build());

        isitma.warmUp();

        verify(indeks).ensureReady();
        var istek = ArgumentCaptor.forClass(Prompt.class);
        verify(model).call(istek.capture());
        // Ayarlar farklı olursa Ollama modeli ilk gerçek istekte yeniden yükler.
        var ayar = (OllamaChatOptions) istek.getValue().getOptions();
        assertThat(ayar.getModel()).isEqualTo("m");
        assertThat(ayar.getKeepAlive()).isEqualTo("30m");
        assertThat(ayar.getNumCtx()).isEqualTo(4096);
        assertThat(ayar.getNumPredict()).isEqualTo(1);
    }

    /** İndeks uzun sürerse istekler vazgeçer, ısıtma vazgeçmez; yoksa sohbet modeli hiç yüklenmezdi. */
    @Test
    @Timeout(value = 10, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
    void warmUp_loadsChatModelEvenWhenTheIndexTakesLongerThanARequestWaits(@TempDir Path klasor) throws Exception {
        when(model.getOptions()).thenReturn(OllamaChatOptions.builder().model("m").build());
        var gomme = new FakeEmbeddingModel();
        var birak = new CountDownLatch(1);
        var girildi = gomme.blockUntil(birak);
        var yavasIndeks = new KnowledgeIndex(new KnowledgeLoader("classpath:coach/notes/*.md"), gomme, "sahte-model",
                klasor.resolve("indeks.json"), 0.5, Duration.ofMillis(50));

        var isinan = Thread.ofPlatform().start(new CoachWarmUp(yavasIndeks, model)::warmUp);
        girildi.await();
        // Isıtmadan sonra gelen istek vazgeçtiğinde ısıtma da sınırı aşmıştır.
        assertThatExceptionOfType(CoachUnavailableException.class)
                .isThrownBy(() -> yavasIndeks.search("hashmap", InterviewCategory.TECHNICAL));
        birak.countDown();
        isinan.join();

        verify(model).call(any(Prompt.class));
    }

    @Test
    void warmUp_failureIsOneWarningWithoutDetails() {
        doThrow(new CoachUnavailableException(new IllegalStateException("gizli metin")))
                .when(indeks).ensureReady();

        try (var gunluk = new CapturedLogs("com.roommates.coach")) {
            isitma.warmUp();

            assertThat(gunluk.messages()).singleElement().asString()
                    .contains("IllegalStateException").doesNotContain("gizli metin");
        }
        verifyNoInteractions(model);
    }

    @Test
    void warmUp_failureOfChatModelDoesNotEscape() {
        when(model.getOptions()).thenReturn(OllamaChatOptions.builder().model("m").build());
        when(model.call(any(Prompt.class))).thenThrow(new IllegalStateException("kapalı"));

        try (var gunluk = new CapturedLogs("com.roommates.coach")) {
            isitma.warmUp();

            assertThat(gunluk.messages()).hasSize(1);
        }
    }
}
