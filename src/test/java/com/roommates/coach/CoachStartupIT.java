package com.roommates.coach;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.test.context.TestPropertySource;

import com.roommates.support.AbstractIT;

/** Test profilinde Ollama adresi kapalı bir porttur; ısıtma açıkken de uygulama ayakta kalmalı. */
@TestPropertySource(properties = {"roommates.coach.warm-up=true", "logging.level.com.roommates.coach=error"})
class CoachStartupIT extends AbstractIT {

    @Test
    void startup_withoutOllama() {
        var cevap = mvc.get().uri("/actuator/health").exchange();

        assertThat(cevap).hasStatusOk();
        assertThat(AbstractIT.<String>read(cevap, "$.status")).isEqualTo("UP");
    }
}
