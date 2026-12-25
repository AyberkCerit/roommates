package com.roommates.common.config;

import java.util.List;

import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.util.StringUtils;

/** Yanlış yapılandırılmış açılışı, veritabanına bağlanmadan önce anlaşılır bir mesajla durdurur. */
@Configuration(proxyBeanMethods = false)
public class ProfileCheck {
    private static final List<String> CANLIDA_ZORUNLU =
            List.of("DB_URL", "DB_USERNAME", "DB_PASSWORD", "JWT_SECRET");

    // Bu tür, diğer bean'ler oluşturulmadan çalışır. Spring, eksik bir veritabanı değişkeninde hata vermez,
    // "${DB_URL}" metnini değer sayar.
    @Bean
    static BeanFactoryPostProcessor profileGuard(Environment ortam) {
        return fabrika -> denetle(ortam);
    }

    private static void denetle(Environment ortam) {
        if (ortam.matchesProfiles("dev & prod")) {
            throw new IllegalStateException("dev ve prod profilleri birlikte kullanılamaz; yalnız birini seçin.");
        }
        if (!ortam.matchesProfiles("prod")) {
            return;
        }
        List<String> eksikler = CANLIDA_ZORUNLU.stream()
                .filter(ad -> !StringUtils.hasText(ortam.getProperty(ad)))
                .toList();
        if (!eksikler.isEmpty()) {
            // Yalnız adlar yazılır, hiçbir değer yazılmaz.
            throw new IllegalStateException("prod profilinde şu ortam değişkenleri eksik ya da boş: "
                    + String.join(", ", eksikler));
        }
    }
}
