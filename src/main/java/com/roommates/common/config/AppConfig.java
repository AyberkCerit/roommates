package com.roommates.common.config;

import java.time.Clock;
import java.time.Duration;
import java.time.temporal.ChronoUnit;

import org.springframework.boot.task.ThreadPoolTaskSchedulerBuilder;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class AppConfig {
    /**
     * {@code @Scheduled} görevlerinin havuzu ({@code spring.task.scheduling}). WebSocket aracısı kendi
     * zamanlayıcısını açınca Boot bunu kurmaz; görevler aracının kalp atışı havuzuna düşerdi.
     */
    @Bean
    public ThreadPoolTaskScheduler taskScheduler(ThreadPoolTaskSchedulerBuilder kurucu) {
        return kurucu.build();
    }

    @Bean
    public Clock clock() {
        // Sütunlar mikrosaniye tutar; daha ince bir an, cevapta görünüp sonraki okumada değişirdi.
        return Clock.tick(Clock.systemUTC(), Duration.of(1, ChronoUnit.MICROS));
    }
}
