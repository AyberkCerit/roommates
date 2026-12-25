package com.roommates.common.config;

import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.Environment;
import org.springframework.util.StringUtils;

/** Yanlış yapılandırılmış açılışı, veritabanına bağlanmadan önce anlaşılır bir mesajla durdurur. */
@Configuration(proxyBeanMethods = false)
public class ProfileCheck {
    private static final List<String> CANLIDA_ZORUNLU =
            List.of("DB_URL", "DB_USERNAME", "DB_PASSWORD", "JWT_SECRET");
    private static final List<String> DEGERI_YAZILMAYACAKLAR = Stream.concat(CANLIDA_ZORUNLU.stream(),
                    Stream.of("SEED_ADMIN_PASSWORD", "SEED_AYSE_PASSWORD", "SEED_MEHMET_PASSWORD",
                            "SEED_INACTIVE_PASSWORD"))
            .toList();

    // Bu tür, diğer bean'ler oluşturulmadan çalışır. Spring, eksik bir veritabanı değişkeninde hata vermez,
    // "${DB_URL}" metnini değer sayar.
    @Bean
    static BeanFactoryPostProcessor profileGuard(Environment ortam) {
        return fabrika -> denetle(ortam);
    }

    private static void denetle(Environment ortam) {
        // Önce bu: aşağıdaki getProperty de değeri çözmeye çalışır.
        yerTutucuIcerenleriReddet((ConfigurableEnvironment) ortam);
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

    /**
     * Spring "${" içeren bir değeri her kullanıldığı yerde yeniden çözer; çözemezse hatası değerin tamamını yazar.
     * Bu yüzden değer çözücüden değil kaynaklardan ham okunur.
     */
    private static void yerTutucuIcerenleriReddet(ConfigurableEnvironment ortam) {
        List<String> hatalilar = DEGERI_YAZILMAYACAKLAR.stream()
                .filter(ad -> ortam.getPropertySources().stream()
                        .map(kaynak -> kaynak.getProperty(ad))
                        .filter(Objects::nonNull)
                        .findFirst()
                        .filter(deger -> deger.toString().contains("${"))
                        .isPresent())
                .toList();
        if (!hatalilar.isEmpty()) {
            throw new IllegalStateException("Şu değişkenlerin değeri \"${\" içeriyor: "
                    + String.join(", ", hatalilar)
                    + ". Spring bunu yer tutucu sayar, bu yüzden böyle bir değer kullanılamaz; değeri değiştirin.");
        }
    }
}
