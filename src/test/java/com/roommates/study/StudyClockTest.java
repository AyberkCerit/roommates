package com.roommates.study;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import com.roommates.study.StudyClock.Interval;
import com.roommates.study.StudyPhase.Kind;

/** 25 dakika odak, 5 dakika mola, 4 tur: toplam 115 dakika, son turdan sonra mola yok. */
class StudyClockTest {
    private static final Instant BASLANGIC = Instant.parse("2026-12-01T10:00:00Z");

    @ParameterizedTest
    @CsvSource({
            "-60, FOCUS, 1, 1500",
            "0, FOCUS, 1, 1500",
            "1499, FOCUS, 1, 1",
            "1500, BREAK, 1, 300",
            "1800, FOCUS, 2, 1500",
            "5399, BREAK, 3, 1",
            "5400, FOCUS, 4, 1500",
            "6899, FOCUS, 4, 1",
            "6900, DONE, 4, 0",
            "100000, DONE, 4, 0"})
    void phaseAt(long saniye, Kind tur, int turNo, long kalan) {
        assertThat(StudyClock.phaseAt(BASLANGIC, 25, 5, 4, BASLANGIC.plusSeconds(saniye)))
                .isEqualTo(new StudyPhase(tur, turNo, kalan));
    }

    // Evre sürerken kalan süre 0 görünmez.
    @Test
    void phaseAt_roundsTheRemainingSecondsUp() {
        Instant an = BASLANGIC.plus(Duration.ofSeconds(1499)).plusMillis(500);

        assertThat(StudyClock.phaseAt(BASLANGIC, 25, 5, 4, an)).isEqualTo(new StudyPhase(Kind.FOCUS, 1, 1));
    }

    @Test
    void endsAt() {
        assertThat(StudyClock.endsAt(BASLANGIC, 25, 5, 4)).isEqualTo(dakika(115));
        assertThat(StudyClock.endsAt(BASLANGIC, 25, 5, 1)).isEqualTo(dakika(25));
    }

    @Test
    void focusSeconds_countsOnlyFocusPhases() {
        // 10-25 arası birinci turdan 15, 30-40 arası ikinci turdan 10 dakika; mola sayılmaz.
        assertThat(odak(dakika(115), aralik(10, 40))).isEqualTo(25 * 60);
        assertThat(odak(dakika(115), aralik(25, 30))).isZero();
    }

    @Test
    void focusSeconds_addsSeparateIntervals() {
        assertThat(odak(dakika(115), aralik(0, 5), aralik(20, 35))).isEqualTo(15 * 60);
    }

    @Test
    void focusSeconds_isLimitedByStartAndEnd() {
        assertThat(odak(dakika(115), aralik(-30, 10))).isEqualTo(10 * 60);
        // Yarım kalan evrenin geçen kısmı sayılır.
        assertThat(odak(dakika(40), aralik(0, 115))).isEqualTo(35 * 60);
        assertThat(odak(dakika(115), aralik(0, 500))).isEqualTo(100 * 60);
        assertThat(odak(dakika(115), aralik(-30, -10))).isZero();
        assertThat(odak(BASLANGIC.minusSeconds(60), aralik(-30, 10))).isZero();
        assertThat(odak(dakika(115))).isZero();
    }

    private static long odak(Instant bitis, Interval... katilimlar) {
        return StudyClock.focusSeconds(BASLANGIC, 25, 5, 4, bitis, List.of(katilimlar));
    }

    private static Interval aralik(long ilk, long son) {
        return new Interval(dakika(ilk), dakika(son));
    }

    private static Instant dakika(long n) {
        return BASLANGIC.plus(Duration.ofMinutes(n));
    }
}
