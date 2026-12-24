package com.roommates.support;

import java.time.Clock;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.roommates.common.security.TokenService;
import com.roommates.user.Role;
import com.roommates.user.RoleRepository;
import com.roommates.user.User;
import com.roommates.user.UserRepository;

/** Giriş ucunu ve parola hesabını atlayarak hızlıca, benzersiz adlı kullanıcı açar. */
public class TestUsers {
    /** Açılan bütün kullanıcıların parolası. */
    public static final String PASSWORD = "Test.2026!";

    private final UserRepository kullaniciDeposu;
    private final RoleRepository rolDeposu;
    private final TokenService tokenServisi;
    private final TransactionTemplate islem;
    private final Clock saat;
    private final String sifreliParola;

    public TestUsers(UserRepository kullaniciDeposu,
                     RoleRepository rolDeposu,
                     TokenService tokenServisi,
                     PasswordEncoder parolaSifreleyici,
                     PlatformTransactionManager islemYoneticisi,
                     Clock saat) {
        this.kullaniciDeposu = kullaniciDeposu;
        this.rolDeposu = rolDeposu;
        this.tokenServisi = tokenServisi;
        this.islem = new TransactionTemplate(islemYoneticisi);
        this.saat = saat;
        this.sifreliParola = parolaSifreleyici.encode(PASSWORD);
    }

    public TestUser create() {
        return olustur("kullanici", Role.USER);
    }

    public TestUser admin() {
        return olustur("yonetici", Role.USER, Role.ADMIN);
    }

    private TestUser olustur(String onEk, String... rolAdlari) {
        String ad = onEk + "-" + UUID.randomUUID().toString().substring(0, 8);
        User kullanici = islem.execute(durum -> {
            Set<Role> roller = new HashSet<>();
            for (String rolAdi : rolAdlari) {
                roller.add(rolDeposu.findByName(rolAdi).orElseThrow());
            }
            User yeni = new User(ad, sifreliParola, ad + "@example.com", ad, true, Instant.now(saat));
            yeni.setRoles(roller);
            return kullaniciDeposu.save(yeni);
        });
        String bearer = "Bearer " + tokenServisi.issue(kullanici.getId()).accessToken();
        return new TestUser(kullanici.getId(), ad, bearer);
    }

    /** {@code bearer}, Authorization başlığına olduğu gibi yazılır ("Bearer " öneki içindedir). */
    public record TestUser(Long id, String username, String bearer) {
    }
}
