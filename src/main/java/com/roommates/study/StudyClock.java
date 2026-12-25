package com.roommates.study;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * Ortak zamanlayıcının hesabı: turlar art arda gelir, aralarında mola vardır, son turdan sonra mola yoktur.
 * Sınır anı sonraki evreye aittir.
 */
public final class StudyClock {
    private StudyClock() {
    }

    /** Kullanıcının oturumda bulunduğu aralık; iki uç da doludur. */
    public record Interval(Instant from, Instant to) {
    }

    /** Oturumun kendiliğinden bittiği an. */
    public static Instant endsAt(Instant start, int focusMin, int breakMin, int rounds) {
        return start.plus(Duration.ofMinutes((long) rounds * focusMin + (long) (rounds - 1) * breakMin));
    }

    /** Başlangıçtan önceki bir an birinci turun başı sayılır. */
    public static StudyPhase phaseAt(Instant start, int focusMin, int breakMin, int rounds, Instant now) {
        Instant an = now.isBefore(start) ? start : now;
        Instant turBasi = start;
        for (int tur = 1; tur <= rounds; tur++) {
            Instant odakSonu = turBasi.plus(Duration.ofMinutes(focusMin));
            if (an.isBefore(odakSonu)) {
                return new StudyPhase(StudyPhase.Kind.FOCUS, tur, kalanSaniye(an, odakSonu));
            }
            turBasi = odakSonu.plus(Duration.ofMinutes(breakMin));
            if (tur < rounds && an.isBefore(turBasi)) {
                return new StudyPhase(StudyPhase.Kind.BREAK, tur, kalanSaniye(an, turBasi));
            }
        }
        return new StudyPhase(StudyPhase.Kind.DONE, rounds, 0);
    }

    /**
     * Katılım aralıklarıyla odak evrelerinin kesişiminin toplamı.
     *
     * @param end      oturumun bittiği an; sonrası sayılmaz
     * @param attended birbiriyle örtüşmeyen aralıklar
     */
    public static long focusSeconds(Instant start, int focusMin, int breakMin, int rounds, Instant end,
                                    List<Interval> attended) {
        Duration toplam = Duration.ZERO;
        Instant odakBasi = start;
        for (int tur = 1; tur <= rounds; tur++) {
            Instant odakSonu = erken(odakBasi.plus(Duration.ofMinutes(focusMin)), end);
            for (Interval aralik : attended) {
                Instant ilk = gec(aralik.from(), odakBasi);
                Instant son = erken(aralik.to(), odakSonu);
                if (ilk.isBefore(son)) {
                    toplam = toplam.plus(Duration.between(ilk, son));
                }
            }
            odakBasi = odakBasi.plus(Duration.ofMinutes((long) focusMin + breakMin));
        }
        return toplam.toSeconds();
    }

    private static long kalanSaniye(Instant an, Instant sinir) {
        return Duration.between(an, sinir).plusSeconds(1).minusNanos(1).toSeconds();
    }

    private static Instant erken(Instant biri, Instant digeri) {
        return biri.isBefore(digeri) ? biri : digeri;
    }

    private static Instant gec(Instant biri, Instant digeri) {
        return biri.isAfter(digeri) ? biri : digeri;
    }
}
