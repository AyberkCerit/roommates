package com.roommates.coach;

import java.nio.file.Path;

import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class CoachConfig {

    @Bean
    public KnowledgeLoader knowledgeLoader() {
        return new KnowledgeLoader("classpath:knowledge/*.md");
    }

    @Bean
    public KnowledgeIndex knowledgeIndex(KnowledgeLoader loader, EmbeddingModel model,
                                         @Value("${spring.ai.ollama.embedding.model}") String modelAdi,
                                         @Value("${roommates.coach.index-file}") Path indeksDosyasi,
                                         @Value("${roommates.coach.similarity-threshold}") double esik) {
        return new KnowledgeIndex(loader, model, modelAdi, indeksDosyasi, esik);
    }

    @Bean
    @ConditionalOnBooleanProperty(name = "roommates.coach.warm-up", matchIfMissing = true)
    public CoachWarmUp coachWarmUp(KnowledgeIndex indeks, ChatModel model) {
        return new CoachWarmUp(indeks, model);
    }
}
