package com.roommates.coach;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/** Koç testlerinin ortak parçaları: test notları, sahte vektörler ve elle ilerletilen saat. */
@TestConfiguration(proxyBeanMethods = false)
class CoachTestBeans {

    @Bean
    @Primary
    KnowledgeLoader testNotes() {
        return new KnowledgeLoader("classpath:coach/notes/*.md");
    }

    @Bean
    @Primary
    FakeEmbeddingModel fakeEmbeddingModel() {
        return new FakeEmbeddingModel();
    }

    @Bean
    @Primary
    TestClock testClock() {
        return new TestClock();
    }

    /** Geçmiş bir günde durur: şema ortaktır ve liste testleri en yeni kaydın kendilerininki olmasını bekler. */
    static class TestClock extends Clock {
        private volatile Instant an = Instant.parse("2026-11-10T12:00:00Z");

        void set(Instant yeni) {
            an = yeni;
        }

        @Override
        public Instant instant() {
            return an;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId dilim) {
            throw new UnsupportedOperationException();
        }
    }
}
