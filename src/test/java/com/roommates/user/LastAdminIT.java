package com.roommates.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.HttpMethod.DELETE;
import static org.springframework.http.HttpMethod.GET;
import static org.springframework.http.HttpMethod.PATCH;
import static org.springframework.http.HttpMethod.PUT;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

import javax.sql.DataSource;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.context.ApplicationContext;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.roommates.support.AbstractIT;
import com.roommates.support.RowLock;
import com.roommates.support.TestUsers;
import com.roommates.support.TestUsers.TestUser;

/** Etkin son ADMIN silinemez, devre dışı bırakılamaz ve rolünü kaybedemez. */
class LastAdminIT extends AbstractIT {
    private JdbcTemplate veritabani;
    private List<Long> kapatilanlar = List.of();

    @BeforeEach
    void hazirla(ApplicationContext baglam) {
        veritabani = new JdbcTemplate(baglam.getBean(DataSource.class));
    }

    /** Şema ortaktır; kapatılan diğer yöneticiler geri açılır. */
    @AfterEach
    void digerleriniAc() {
        kapatilanlar.forEach(id -> veritabani.update("UPDATE users SET enabled = 1 WHERE id = ?", id));
    }

    @ParameterizedTest
    @ValueSource(strings = {"ME", "DELETE", "PUT_DISABLE", "PUT_ROLE", "PATCH_DISABLE", "PATCH_ROLE"})
    void lastEnabledAdmin_staysOverEveryPath(String yol) {
        TestUser tek = users.admin();
        yalnizBunlarKalsin(tek);

        MvcTestResult sonuc = kendiniCikar(yol, tek);

        assertThat(sonuc).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat((String) read(sonuc, "$.message")).contains("son");
        MvcTestResult hesap = send(GET, tek, "/api/users/" + tek.id(), null);
        assertThat(hesap).hasStatus(HttpStatus.OK);
        assertThat((Boolean) read(hesap, "$.enabled")).isTrue();
        assertThat((List<String>) read(hesap, "$.roles")).contains(Role.ADMIN);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ME", "DELETE", "PUT_DISABLE", "PUT_ROLE", "PATCH_DISABLE", "PATCH_ROLE"})
    void anotherEnabledAdmin_makesItPossible(String yol) {
        TestUser giden = users.admin();
        TestUser kalan = users.admin();
        yalnizBunlarKalsin(giden, kalan);

        assertThat(kendiniCikar(yol, giden).getResponse().getStatus()).isIn(200, 204);
    }

    @Test
    void harmlessChanges_andDisabledAdmins_areNotBlocked() {
        TestUser tek = users.admin();
        TestUser kapali = users.admin();
        yalnizBunlarKalsin(tek);
        veritabani.update("UPDATE users SET enabled = 0 WHERE id = ?", kapali.id());

        assertThat(send(PATCH, tek, "/api/users/" + tek.id(), "{\"displayName\": \"Yeni\"}")).hasStatus(HttpStatus.OK);
        assertThat(send(PATCH, tek, "/api/users/" + tek.id(),
                "{\"roles\": [\"ROLE_USER\", \"ROLE_ADMIN\"], \"enabled\": true}")).hasStatus(HttpStatus.OK);
        assertThat(send(PUT, tek, "/api/users/" + tek.id(), govde(tek, "ROLE_ADMIN", true))).hasStatus(HttpStatus.OK);
        assertThat(send(DELETE, tek, "/api/users/" + kapali.id(), null)).hasStatus(HttpStatus.NO_CONTENT);
    }

    /** İki yöneticinin aynı anda kendini çıkarması: biri reddedilir, bir yönetici kalır. */
    @ParameterizedTest
    @ValueSource(strings = {"ME", "PATCH_DISABLE", "PATCH_ROLE", "PUT_ROLE"})
    void twoParallelRequests_leaveOneAdmin(String yol) throws Exception {
        for (int tur = 0; tur < 5; tur++) {
            TestUser biri = users.admin();
            TestUser digeri = users.admin();
            yalnizBunlarKalsin(biri, digeri);

            List<Integer> durumlar = birlikte(kisi -> kendiniCikar(yol, kisi), biri, digeri);

            assertThat(durumlar).filteredOn(durum -> durum == 400).hasSize(1);
            assertThat(durumlar).filteredOn(durum -> durum < 300).hasSize(1);
            assertThat(etkinYoneticiler()).hasSize(1);
            digerleriniAc();
        }
    }

    /**
     * Devre dışı bir yöneticinin silinmesi kullanıcı kilidini beklerken o etkinleştirilir ve kalan tek etkin
     * yönetici odur.
     */
    @Test
    void adminEnabledWhileBeingDeleted_isNotDeletedAsTheLastOne(ApplicationContext baglam) throws Exception {
        // Hedef önce açılır: kilitler artan numarayla alındığı için isteyenin satırı hedef beklenirken boştadır.
        TestUser hedef = users.admin();
        TestUser isteyen = users.admin();
        yalnizBunlarKalsin(isteyen);
        veritabani.update("UPDATE users SET enabled = 0 WHERE id = ?", hedef.id());

        MvcTestResult sonuc = RowLock.whileRequestWaits(baglam.getBean(DataSource.class), "users", hedef.id(),
                () -> send(DELETE, isteyen, "/api/users/" + hedef.id(), null),
                "UPDATE users SET enabled = 1 WHERE id = " + hedef.id(),
                "UPDATE users SET enabled = 0 WHERE id = " + isteyen.id())
                .get(30, TimeUnit.SECONDS);

        veritabani.update("UPDATE users SET enabled = 1 WHERE id = ?", isteyen.id());
        assertThat(sonuc).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat(etkinYoneticiler()).contains(hedef.id());
    }

    private MvcTestResult kendiniCikar(String yol, TestUser kisi) {
        String hesap = "/api/users/" + kisi.id();
        return switch (yol) {
            case "ME" -> send(DELETE, kisi, "/api/me", "{\"password\": \"" + TestUsers.PASSWORD + "\"}");
            case "DELETE" -> send(DELETE, kisi, hesap, null);
            case "PUT_DISABLE" -> send(PUT, kisi, hesap, govde(kisi, "ROLE_ADMIN", false));
            case "PUT_ROLE" -> send(PUT, kisi, hesap, govde(kisi, "ROLE_USER", true));
            case "PATCH_DISABLE" -> send(PATCH, kisi, hesap, "{\"enabled\": false}");
            default -> send(PATCH, kisi, hesap, "{\"roles\": [\"ROLE_USER\"]}");
        };
    }

    private static String govde(TestUser kisi, String rol, boolean etkin) {
        return "{\"username\": \"" + kisi.username() + "\", \"password\": \"" + TestUsers.PASSWORD + "\", "
                + "\"email\": \"" + kisi.username() + "@example.com\", \"displayName\": \"Ad\", \"enabled\": " + etkin
                + ", \"roles\": [\"" + rol + "\"]}";
    }

    private void yalnizBunlarKalsin(TestUser... kalanlar) {
        List<Long> kalanNumaralar = List.of(kalanlar).stream().map(TestUser::id).toList();
        kapatilanlar = etkinYoneticiler().stream().filter(id -> !kalanNumaralar.contains(id)).toList();
        kapatilanlar.forEach(id -> veritabani.update("UPDATE users SET enabled = 0 WHERE id = ?", id));
    }

    private List<Long> etkinYoneticiler() {
        return veritabani.queryForList("SELECT u.id FROM users u JOIN user_roles ur ON ur.user_id = u.id "
                + "JOIN roles r ON r.id = ur.role_id WHERE r.name = 'ROLE_ADMIN' AND u.enabled = 1", Long.class);
    }

    private static List<Integer> birlikte(Function<TestUser, MvcTestResult> istek, TestUser biri, TestUser digeri)
            throws Exception {
        CyclicBarrier kapi = new CyclicBarrier(2);
        List<CompletableFuture<Integer>> istekler = List.of(biri, digeri).stream()
                .map(kisi -> CompletableFuture.supplyAsync(() -> {
                    try {
                        kapi.await(10, TimeUnit.SECONDS);
                    } catch (Exception hata) {
                        throw new IllegalStateException(hata);
                    }
                    return istek.apply(kisi).getResponse().getStatus();
                }))
                .toList();
        return List.of(istekler.get(0).get(30, TimeUnit.SECONDS), istekler.get(1).get(30, TimeUnit.SECONDS));
    }
}
