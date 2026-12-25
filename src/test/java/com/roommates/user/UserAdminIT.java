package com.roommates.user;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.ApplicationContext;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.roommates.support.AbstractIT;
import com.roommates.support.TestUsers.TestUser;

/** ADMIN'in kullanıcı ekleme ve güncellemesi (HSP-02). */
class UserAdminIT extends AbstractIT {
    private static final String PAROLA = "Ilk.Parola.2026";

    private JdbcTemplate veritabani;
    private TestUser yonetici;
    private String ad;

    @BeforeEach
    void hazirla(ApplicationContext baglam) {
        veritabani = new JdbcTemplate(baglam.getBean(DataSource.class));
        yonetici = users.admin();
        ad = "yonetilen-" + UUID.randomUUID().toString().substring(0, 8);
    }

    @Test
    void create_withRolesAndDisabled() {
        MvcTestResult yeni = gonder(HttpMethod.POST, "/api/users", govde(ad, PAROLA, "ROLE_ADMIN", false));

        assertThat(yeni).hasStatus(HttpStatus.CREATED);
        assertThat((Boolean) read(yeni, "$.enabled")).isFalse();
        assertThat((List<String>) read(yeni, "$.roles")).containsExactly("ROLE_ADMIN");
        assertParolaArgon2(id(yeni));
        MvcTestResult giris = girisYap(ad, PAROLA);
        assertThat(giris).hasStatus(HttpStatus.UNAUTHORIZED);
        assertThat(giris).bodyJson().extractingPath("$.message").isEqualTo("Hesap pasif");
    }

    @Test
    void put_changesEveryField() {
        Long id = id(gonder(HttpMethod.POST, "/api/users", govde(ad, PAROLA, "ROLE_USER", true)));
        assertThat(girisYap(ad, PAROLA)).hasStatus(HttpStatus.OK);
        String yeniAd = ad + "-yeni";

        MvcTestResult guncel = gonder(HttpMethod.PUT, "/api/users/" + id,
                govde(yeniAd, "Ikinci.Parola.2026", "ROLE_ADMIN", false));

        assertThat(guncel).hasStatus(HttpStatus.OK);
        assertThat((String) read(guncel, "$.username")).isEqualTo(yeniAd);
        assertThat((String) read(guncel, "$.email")).isEqualTo(yeniAd + "@example.com");
        assertThat((String) read(guncel, "$.displayName")).isEqualTo("Ad " + yeniAd);
        assertThat((Boolean) read(guncel, "$.enabled")).isFalse();
        assertThat((List<String>) read(guncel, "$.roles")).containsExactly("ROLE_ADMIN");
        assertParolaArgon2(id);

        assertThat(gonder(HttpMethod.PATCH, "/api/users/" + id, "{\"enabled\": true}")).hasStatus(HttpStatus.OK);
        assertThat(girisYap(yeniAd, "Ikinci.Parola.2026")).hasStatus(HttpStatus.OK);
        assertThat(girisYap(yeniAd, PAROLA)).hasStatus(HttpStatus.UNAUTHORIZED);
    }

    @ParameterizedTest
    @ValueSource(strings = {"POST", "PUT", "PATCH"})
    void unknownRole_isRefused(String metot) {
        String yol = hedefYol(metot);

        MvcTestResult sonuc = gonder(HttpMethod.valueOf(metot), yol, govde(ad, PAROLA, "ROLE_YOK", true));

        assertThat(sonuc).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(sonuc).bodyJson().extractingPath("$.message").isEqualTo("Bilinmeyen rol: ROLE_YOK");
    }

    @Test
    void patch_withId_isRefused() {
        TestUser hedef = users.create();

        MvcTestResult sonuc = gonder(HttpMethod.PATCH, "/api/users/" + hedef.id(),
                "{\"id\": " + hedef.id() + ", \"displayName\": \"Başka\"}");

        assertThat(sonuc).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(sonuc).bodyJson().extractingPath("$.message")
                .isEqualTo("Birincil anahtar (id) PATCH ile değiştirilemez");
    }

    @ParameterizedTest
    @ValueSource(strings = {"POST", "PUT", "PATCH"})
    void passwordLimits(String metot) {
        for (int uzunluk : List.of(7, 73)) {
            MvcTestResult sonuc = gonder(HttpMethod.valueOf(metot), hedefYol(metot),
                    govde(ad, "a".repeat(uzunluk), "ROLE_USER", true));
            assertThat(sonuc).as("%s %d", metot, uzunluk).hasStatus(HttpStatus.BAD_REQUEST);
            assertThat(sonuc).bodyJson().extractingPath("$.fieldErrors[*].field").asArray().containsOnly("password");
        }
        for (int uzunluk : List.of(8, 72)) {
            ad = ad + "x";
            assertThat(gonder(HttpMethod.valueOf(metot), hedefYol(metot),
                    govde(ad, "a".repeat(uzunluk), "ROLE_USER", true)))
                    .as("%s %d", metot, uzunluk).matches(sonuc -> sonuc.getResponse().getStatus() / 100 == 2);
        }
    }

    // POST yeni kayıt açar; PUT ve PATCH var olan bir kullanıcıya gider.
    private String hedefYol(String metot) {
        return metot.equals("POST") ? "/api/users" : "/api/users/" + users.create().id();
    }

    private static String govde(String ad, String parola, String rol, boolean aktif) {
        return "{\"username\": \"" + ad + "\", \"password\": \"" + parola + "\", \"email\": \"" + ad
                + "@example.com\", \"displayName\": \"Ad " + ad + "\", \"roles\": [\"" + rol
                + "\"], \"enabled\": " + aktif + "}";
    }

    private void assertParolaArgon2(Long id) {
        assertThat(veritabani.queryForObject("SELECT password FROM users WHERE id = ?", String.class, id))
                .startsWith("$argon2id$");
    }

    private MvcTestResult gonder(HttpMethod metot, String yol, String govde) {
        return send(metot, yonetici, yol, govde);
    }

    private MvcTestResult girisYap(String kullaniciAdi, String parola) {
        return mvc.post().uri("/api/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content("{\"username\": \"" + kullaniciAdi + "\", \"password\": \"" + parola + "\"}").exchange();
    }

    private static Long id(MvcTestResult sonuc) {
        assertThat(sonuc).hasStatus(HttpStatus.CREATED);
        Integer id = read(sonuc, "$.id");
        return id.longValue();
    }
}
