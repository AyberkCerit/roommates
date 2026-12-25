package com.roommates.user;

import jakarta.validation.Validator;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import com.roommates.auth.dto.RegisterRequest;

/**
 * Açılışta parolası yapılandırılmış hesapları kurar: dev profilinde dört örnek kullanıcı, diğer durumlarda
 * yalnız SEED_ADMIN_PASSWORD verilmişse {@code admin}.
 */
@Component
public class UserSeeder implements ApplicationRunner {
    private final UserService kullaniciServisi;
    private final String adminParolasi;
    private final String ayseParolasi;
    private final String mehmetParolasi;
    private final String pasifParolasi;

    public UserSeeder(UserService kullaniciServisi,
                      Validator dogrulayici,
                      @Value("${roommates.seed.admin-password}") String adminParolasi,
                      @Value("${roommates.seed.ayse-password:}") String ayseParolasi,
                      @Value("${roommates.seed.mehmet-password:}") String mehmetParolasi,
                      @Value("${roommates.seed.inactive-password:}") String pasifParolasi) {
        // Yönetici parolası kayıttaki kurala uyar; mesaj değeri taşımaz.
        if (StringUtils.hasText(adminParolasi)
                && !dogrulayici.validateValue(RegisterRequest.class, "password", adminParolasi).isEmpty()) {
            throw new IllegalStateException("SEED_ADMIN_PASSWORD kayıttaki parola kuralına uymuyor: "
                    + "8-72 karakter olmalı.");
        }
        this.kullaniciServisi = kullaniciServisi;
        this.adminParolasi = adminParolasi;
        this.ayseParolasi = ayseParolasi;
        this.mehmetParolasi = mehmetParolasi;
        this.pasifParolasi = pasifParolasi;
    }

    @Override
    public void run(ApplicationArguments args) {
        kullaniciServisi.seedDefaultUsers(adminParolasi, ayseParolasi, mehmetParolasi, pasifParolasi);
    }
}
