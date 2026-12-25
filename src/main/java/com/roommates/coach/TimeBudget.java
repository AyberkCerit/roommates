package com.roommates.coach;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;

import org.slf4j.MDC;

import com.roommates.common.error.CoachUnavailableException;

/**
 * Birkaç adımın toplam süresi. Her adım ayrı iş parçacığında çalışır: süre dolunca çağıran beklemeyi bırakır ve
 * adım kesilir; bağlantıyı kabul edip hiç cevap vermeyen bir sunucu da sınırı aşamaz.
 */
final class TimeBudget {
    private final long bitis;

    /** Süre, nesne oluşturulunca başlar. */
    TimeBudget(Duration limit) {
        this.bitis = System.nanoTime() + limit.toNanos();
    }

    boolean isSpent() {
        return kalanNano() <= 0;
    }

    /** @throws CoachUnavailableException adım kalan sürede bitmediyse; adımın kendi hatası olduğu gibi geçer */
    <T> T run(Supplier<T> step) {
        // MDC iş parçacığına aittir; kopyalanmazsa adımın günlük satırlarında istek kimliği olmaz.
        Map<String, String> gunlukBaglami = MDC.getCopyOfContextMap();
        FutureTask<T> gorev = new FutureTask<>(() -> {
            if (gunlukBaglami != null) {
                MDC.setContextMap(gunlukBaglami);
            }
            return step.get();
        });
        Thread.ofVirtual().name("coach-step").start(gorev);
        try {
            return gorev.get(kalanNano(), TimeUnit.NANOSECONDS);
        } catch (TimeoutException hata) {
            gorev.cancel(true);
            throw new CoachUnavailableException(hata);
        } catch (InterruptedException hata) {
            gorev.cancel(true);
            Thread.currentThread().interrupt();
            throw new CoachUnavailableException(hata);
        } catch (ExecutionException hata) {
            if (hata.getCause() instanceof Error agirHata) {
                throw agirHata;
            }
            // Supplier denetlenen hata fırlatamaz.
            throw (RuntimeException) hata.getCause();
        }
    }

    private long kalanNano() {
        return bitis - System.nanoTime();
    }
}
