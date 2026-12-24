package com.roommates.coach;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.ollama.api.OllamaChatOptions;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.NestedExceptionUtils;

/** İndeksi hazırlar ve sohbet modelini belleğe aldırır; ilk mülakatçı yüklemeyi beklemesin. */
public class CoachWarmUp {
    private static final Logger logYazici = LoggerFactory.getLogger(CoachWarmUp.class);

    private final KnowledgeIndex indeks;
    private final ChatModel model;

    public CoachWarmUp(KnowledgeIndex indeks, ChatModel model) {
        this.indeks = indeks;
        this.model = model;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void startInBackground() {
        Thread.ofVirtual().name("coach-warm-up").start(this::warmUp);
    }

    public void warmUp() {
        try {
            indeks.ensureReady();
            // Varsayılan ayarlardan türetilir: farklı ayar Ollama'ya modeli yeniden yükletir.
            OllamaChatOptions ayarlar = ((OllamaChatOptions) model.getOptions()).mutate().numPredict(1).build();
            model.call(new Prompt("Merhaba", ayarlar));
        } catch (RuntimeException hata) {
            // Mesaj yazılmaz: model sunucusunun cevabını taşıyabilir.
            logYazici.warn("Mülakat koçu önceden hazırlanamadı ({}); ilk istek daha uzun sürebilir.",
                    NestedExceptionUtils.getMostSpecificCause(hata).getClass().getSimpleName());
        }
    }
}
