package com.roommates.study;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.scheduling.config.ScheduledTaskRegistrar;

import com.roommates.support.CapturedLogs;

class StudyTickerTest {
    private static final Instant SIMDI = Instant.parse("2026-12-01T12:00:00Z");

    private final StudySessionRepository oturumDeposu = mock(StudySessionRepository.class);
    private final StudySessionService oturumServisi = mock(StudySessionService.class);
    private final Clock saat = Clock.fixed(SIMDI, ZoneOffset.UTC);
    private final StudyTimerRegistry defter = new StudyTimerRegistry(oturumDeposu, saat);
    private final StudyTicker ticker = new StudyTicker(defter, oturumServisi, oturumDeposu,
            mock(ApplicationEventPublisher.class), saat);

    @Test
    void withoutRunningSessions_theDatabaseIsNotTouched() {
        ticker.tick();

        verifyNoInteractions(oturumDeposu, oturumServisi);
    }

    /** Kilitte bekleyen bir oturum sonrakinin evresini bayatlatmasın. */
    @Test
    void theClockIsReadForEverySession() {
        Instant sonra = SIMDI.plusSeconds(7);
        Clock ilerleyen = mock(Clock.class);
        when(ilerleyen.instant()).thenReturn(SIMDI, sonra);
        StudyTicker okuyan = new StudyTicker(defter, oturumServisi, oturumDeposu,
                mock(ApplicationEventPublisher.class), ilerleyen);
        Instant eski = SIMDI.minusSeconds(100_000);
        defter.register(new TimerStarted(1L, 10L, eski, 25, 5, 4));
        defter.register(new TimerStarted(2L, 20L, eski, 25, 5, 4));

        okuyan.tick();

        ArgumentCaptor<Instant> anlar = ArgumentCaptor.forClass(Instant.class);
        verify(oturumServisi, times(2)).finishIfDue(any(), any(), anlar.capture());
        assertThat(anlar.getAllValues()).containsExactly(SIMDI, sonra);
    }

    @Test
    void schedule_usesAFixedDelay_andADashSwitchesItOff() {
        ScheduledTaskRegistrar acik = new ScheduledTaskRegistrar();
        new StudyTickSchedule(ticker, "1s").configureTasks(acik);
        ScheduledTaskRegistrar kapali = new ScheduledTaskRegistrar();
        new StudyTickSchedule(ticker, "-").configureTasks(kapali);

        assertThat(acik.getFixedDelayTaskList()).singleElement()
                .satisfies(gorev -> assertThat(gorev.getIntervalDuration()).isEqualTo(Duration.ofSeconds(1)));
        assertThat(kapali.hasTasks()).isFalse();
    }

    @Test
    void failingSession_doesNotStopTheOthers_andIsLoggedOnce() {
        Instant eski = SIMDI.minusSeconds(100_000);
        defter.register(new TimerStarted(1L, 10L, eski, 25, 5, 4));
        defter.register(new TimerStarted(2L, 20L, eski, 25, 5, 4));
        doThrow(new CannotAcquireLockException("gizli ileti")).when(oturumServisi).finishIfDue(10L, 1L, SIMDI);

        try (CapturedLogs gunluk = new CapturedLogs(StudyTicker.class.getName())) {
            ticker.tick();
            ticker.tick();

            assertThat(gunluk.events()).hasSize(1);
            assertThat(gunluk.messages().get(0)).contains("id=1").doesNotContain("gizli");
            assertThat(gunluk.events().get(0).getThrowableProxy()).isNull();
        }
        verify(oturumServisi, times(2)).finishIfDue(10L, 1L, SIMDI);
        verify(oturumServisi, times(2)).finishIfDue(20L, 2L, SIMDI);
    }
}
