package com.roommates.common.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.security.crypto.password.PasswordEncoder;

/** Her Argon2 hesabı 16 MB tutar; aynı anda sınırdan fazlası çalışırsa bellek biter. */
@Timeout(20)
class BoundedPasswordEncoderTest {
    private final AtomicInteger suren = new AtomicInteger();
    private final AtomicInteger enCok = new AtomicInteger();

    @Test
    void neverMoreThanLimitAtOnce() throws Exception {
        PasswordEncoder sinirli = new BoundedPasswordEncoder(yavasKodlayici(), 3);

        List<Future<?>> isler = new ArrayList<>();
        try (var havuz = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < 30; i++) {
                isler.add(i % 2 == 0
                        ? havuz.submit(() -> sinirli.encode("parola"))
                        : havuz.submit(() -> sinirli.matches("parola", "ozet")));
            }
        }
        for (Future<?> is : isler) {
            is.get();
        }

        assertThat(enCok).hasValue(3);
    }

    @Test
    void failedCall_releasesItsPlace() {
        PasswordEncoder sinirli = new BoundedPasswordEncoder(new PasswordEncoder() {
            @Override
            public String encode(CharSequence parola) {
                throw new IllegalStateException("özet hatası");
            }

            @Override
            public boolean matches(CharSequence parola, String ozet) {
                throw new IllegalStateException("özet hatası");
            }
        }, 1);

        for (int i = 0; i < 3; i++) {
            assertThatThrownBy(() -> sinirli.encode("parola")).isInstanceOf(IllegalStateException.class);
            assertThatThrownBy(() -> sinirli.matches("parola", "ozet")).isInstanceOf(IllegalStateException.class);
        }
    }

    private PasswordEncoder yavasKodlayici() {
        return new PasswordEncoder() {
            @Override
            public String encode(CharSequence parola) {
                return say(() -> "ozet");
            }

            @Override
            public boolean matches(CharSequence parola, String ozet) {
                return say(() -> true);
            }
        };
    }

    private <T> T say(Supplier<T> is) {
        enCok.accumulateAndGet(suren.incrementAndGet(), Math::max);
        try {
            Thread.sleep(20);
            return is.get();
        } catch (InterruptedException kesildi) {
            throw new IllegalStateException(kesildi);
        } finally {
            suren.decrementAndGet();
        }
    }
}
