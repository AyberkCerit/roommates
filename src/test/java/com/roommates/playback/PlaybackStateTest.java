package com.roommates.playback;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;

import org.junit.jupiter.api.Test;

/** Konum hesabı ve ölçüm anının hep ilerlemesi. */
class PlaybackStateTest {
    private static final Instant AN = Instant.parse("2026-12-26T10:00:00Z");

    @Test
    void whilePlaying_thePositionAdvancesWithTheClock() {
        PlaybackState durum = durum(true, 10);

        assertThat(durum.positionAt(AN)).isEqualTo(10);
        assertThat(durum.positionAt(AN.plusSeconds(5))).isEqualTo(15);
        assertThat(durum.positionAt(AN.plusMillis(1500))).isEqualTo(11.5);
    }

    @Test
    void whilePaused_thePositionStays() {
        assertThat(durum(false, 15).positionAt(AN.plusSeconds(3600))).isEqualTo(15);
    }

    @Test
    void aClockThatStepsBack_neverLowersThePosition() {
        assertThat(durum(true, 10).positionAt(AN.minusSeconds(60))).isEqualTo(10);
    }

    @Test
    void measuredAt_growsWithEveryChange() {
        PlaybackState durum = durum(false, 0);

        durum.change(null, false, 0, AN);
        assertThat(durum.getMeasuredAt()).isEqualTo(AN.plusNanos(1000));
        durum.change(null, false, 0, AN.minusSeconds(60));
        assertThat(durum.getMeasuredAt()).isEqualTo(AN.plusNanos(2000));
        durum.change(null, false, 0, AN.plusSeconds(1).plusNanos(1999));
        assertThat(durum.getMeasuredAt()).isEqualTo(AN.plusSeconds(1).plusNanos(1000));
    }

    private static PlaybackState durum(boolean oynuyor, double konum) {
        PlaybackState durum = new PlaybackState(1L);
        durum.change(null, oynuyor, konum, AN);
        return durum;
    }
}
