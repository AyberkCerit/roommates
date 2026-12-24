package com.roommates.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doAnswer;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

import org.springframework.transaction.support.TransactionTemplate;

import com.roommates.room.RoomRepository;

/** "Kilit transaction'ın ilk sorgusudur" kuralını deterministik sınamak için. */
public final class RoomLock {
    private RoomLock() {
    }

    /**
     * Odayı yeni bir transaction'da kilitler ve isteği başka iş parçacığında başlatır; istek oda kilidini
     * istediğinde {@code arada} çalışıp commit edilir. {@code arada} JdbcTemplate ve {@link TestRooms} ile
     * yazabilir; ikisi de bu transaction'a katılır.
     *
     * @param odaDeposu {@code @MockitoSpyBean} ile izlenen depo
     * @return sonucu henüz beklenmemiş istek
     */
    public static <T> CompletableFuture<T> whileRequestWaits(RoomRepository odaDeposu, TransactionTemplate islem,
                                                             Long roomId, Supplier<T> istek, Runnable arada) {
        CountDownLatch kilitIstendi = new CountDownLatch(1);
        return islem.execute(durum -> {
            odaDeposu.findByIdForUpdate(roomId);
            doAnswer(cagri -> {
                kilitIstendi.countDown();
                return cagri.callRealMethod();
            }).when(odaDeposu).findByIdForUpdate(roomId);

            CompletableFuture<T> bekleyen = CompletableFuture.supplyAsync(istek);
            try {
                assertThat(kilitIstendi.await(10, TimeUnit.SECONDS)).isTrue();
            } catch (InterruptedException hata) {
                throw new IllegalStateException(hata);
            }
            arada.run();
            return bekleyen;
        });
    }
}
