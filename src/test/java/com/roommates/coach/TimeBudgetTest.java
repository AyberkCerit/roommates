package com.roommates.coach;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.slf4j.MDC;

import com.roommates.common.error.CoachUnavailableException;

@Timeout(value = 10, threadMode = Timeout.ThreadMode.SEPARATE_THREAD)
class TimeBudgetTest {

    @Test
    void run_returnsTheResultOfTheStep() {
        var sure = new TimeBudget(Duration.ofSeconds(5));

        assertThat(sure.run(() -> "cevap")).isEqualTo("cevap");
        assertThat(sure.isSpent()).isFalse();
    }

    @Test
    void run_carriesTheLogContextToTheStepThread() {
        MDC.put("requestId", "kimlik-1");
        try {
            var sure = new TimeBudget(Duration.ofSeconds(5));

            assertThat(sure.run(() -> MDC.get("requestId"))).isEqualTo("kimlik-1");
            MDC.remove("requestId");
            assertThat(sure.run(() -> MDC.get("requestId") == null)).isTrue();
        } finally {
            MDC.remove("requestId");
        }
    }

    @Test
    void run_interruptsTheStepWhenTimeIsUp() throws InterruptedException {
        var sure = new TimeBudget(Duration.ofMillis(100));
        var kesildi = new CountDownLatch(1);

        assertThatExceptionOfType(CoachUnavailableException.class).isThrownBy(() -> sure.run(() -> {
            try {
                return new CountDownLatch(1).await(1, TimeUnit.MINUTES);
            } catch (InterruptedException hata) {
                kesildi.countDown();
                return null;
            }
        })).withCauseInstanceOf(TimeoutException.class);

        assertThat(kesildi.await(5, TimeUnit.SECONDS)).isTrue();
        assertThat(sure.isSpent()).isTrue();
    }

    @Test
    void run_passesTheFailureOfTheStepOnUnchanged() {
        var sure = new TimeBudget(Duration.ofSeconds(5));
        var hata = new IllegalArgumentException("adımın hatası");
        var agirHata = new StackOverflowError();

        assertThatThrownBy(() -> sure.run(() -> {
            throw hata;
        })).isSameAs(hata);
        assertThatThrownBy(() -> sure.run(() -> {
            throw agirHata;
        })).isSameAs(agirHata);
    }

    @Test
    void run_interruptedCallerStopsTheStepAndStaysInterrupted() {
        var sure = new TimeBudget(Duration.ofSeconds(5));

        Thread.currentThread().interrupt();

        assertThatExceptionOfType(CoachUnavailableException.class)
                .isThrownBy(() -> sure.run(() -> "geç kaldı"))
                .withCauseInstanceOf(InterruptedException.class);
        assertThat(Thread.interrupted()).isTrue();
    }
}
