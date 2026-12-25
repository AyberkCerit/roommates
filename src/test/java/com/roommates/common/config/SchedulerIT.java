package com.roommates.common.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationContext;
import org.springframework.scheduling.TaskScheduler;

import com.roommates.support.AbstractIT;

/** Oda temizliği sürerken çalışma sayaçları durmaz; aynı görev yine üst üste binmez. */
class SchedulerIT extends AbstractIT {
    @Test
    void aBusyTask_doesNotStopTheOthers(ApplicationContext baglam) throws Exception {
        TaskScheduler zamanlayici = baglam.getBean("taskScheduler", TaskScheduler.class);
        CountDownLatch uzunIs = new CountDownLatch(1);
        CountDownLatch digeri = new CountDownLatch(1);
        try {
            zamanlayici.schedule(() -> bekle(uzunIs, 30_000), Instant.now());
            zamanlayici.schedule(digeri::countDown, Instant.now().plusMillis(200));

            assertThat(digeri.await(5, TimeUnit.SECONDS)).isTrue();
        } finally {
            uzunIs.countDown();
        }
    }

    @Test
    void aFixedDelayTask_neverOverlapsItself(ApplicationContext baglam) throws Exception {
        TaskScheduler zamanlayici = baglam.getBean("taskScheduler", TaskScheduler.class);
        AtomicInteger calisan = new AtomicInteger();
        AtomicInteger enCok = new AtomicInteger();
        CountDownLatch turlar = new CountDownLatch(5);

        ScheduledFuture<?> gorev = zamanlayici.scheduleWithFixedDelay(() -> {
            enCok.accumulateAndGet(calisan.incrementAndGet(), Math::max);
            bekle(new CountDownLatch(1), 50);
            calisan.decrementAndGet();
            turlar.countDown();
        }, Duration.ofMillis(1));

        try {
            assertThat(turlar.await(10, TimeUnit.SECONDS)).isTrue();
        } finally {
            gorev.cancel(true);
        }
        assertThat(enCok).hasValue(1);
    }

    private static void bekle(CountDownLatch kapi, long enFazlaMs) {
        try {
            kapi.await(enFazlaMs, TimeUnit.MILLISECONDS);
        } catch (InterruptedException kesildi) {
            Thread.currentThread().interrupt();
        }
    }
}
