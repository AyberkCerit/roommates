package com.roommates.user;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

@Component
public class UserSeeder implements ApplicationRunner {
    private final UserService kullaniciServisi;
    private final String adminParolasi;
    private final String ayseParolasi;
    private final String mehmetParolasi;
    private final String pasifParolasi;

    public UserSeeder(UserService kullaniciServisi,
                      @Value("${roommates.seed.admin-password}") String adminParolasi,
                      @Value("${roommates.seed.ayse-password}") String ayseParolasi,
                      @Value("${roommates.seed.mehmet-password}") String mehmetParolasi,
                      @Value("${roommates.seed.inactive-password}") String pasifParolasi) {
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
