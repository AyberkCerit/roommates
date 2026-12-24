package com.roommates.user;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import jakarta.persistence.EntityManagerFactory;

import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationContext;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MvcTestResult;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.jayway.jsonpath.JsonPath;
import com.roommates.support.AbstractIT;
import com.roommates.support.CapturedLogs;
import com.roommates.support.TestUsers.TestUser;

class UserListIT extends AbstractIT {
    private UserRepository kullaniciDeposu;
    private TransactionTemplate islem;
    private Statistics istatistik;
    private TestUser yonetici;

    @BeforeEach
    void hazirla(ApplicationContext baglam) {
        kullaniciDeposu = baglam.getBean(UserRepository.class);
        islem = new TransactionTemplate(baglam.getBean(PlatformTransactionManager.class));
        istatistik = baglam.getBean(EntityManagerFactory.class).unwrap(SessionFactory.class).getStatistics();
        yonetici = users.admin();
    }

    @Test
    void list_isSortedByUsernameByDefault() {
        // "0000" öneki listenin başına düşer; ters sırayla eklenir ki id sırası sonucu vermesin.
        String onEk = "0000-" + UUID.randomUUID().toString().substring(0, 8);
        ekle(onEk + "-b", true);
        ekle(onEk + "-a", false);

        MvcTestResult sonuc = listele("size", "100");
        List<String> adlar = oku(sonuc, "$.content[*].username");
        assertThat(adlar).containsSubsequence(onEk + "-a", onEk + "-b");
        assertThat((Integer) oku(sonuc, "$.totalElements")).isGreaterThanOrEqualTo(3);

        // enabled filtresi sayfalamayla birlikte çalışır.
        MvcTestResult pasifler = listele("enabled", "false", "size", "100");
        assertThat((List<String>) oku(pasifler, "$.content[*].username"))
                .contains(onEk + "-a").doesNotContain(onEk + "-b");
        assertThat((List<Boolean>) oku(pasifler, "$.content[*].enabled")).containsOnly(false);
    }

    @Test
    void list_sortsByCreatedAtAndPaginates() {
        TestUser ilk = users.create();
        TestUser ikinci = users.create();

        MvcTestResult birinciSayfa = listele("size", "1", "sort", "createdAt,desc");
        MvcTestResult ikinciSayfa = listele("size", "1", "page", "1", "sort", "createdAt,desc");

        assertThat((List<String>) oku(birinciSayfa, "$.content[*].username")).containsExactly(ikinci.username());
        assertThat((List<String>) oku(ikinciSayfa, "$.content[*].username")).containsExactly(ilk.username());
        assertThat((List<String>) oku(ikinciSayfa, "$.content[0].roles")).containsExactly(Role.USER);
    }

    @Test
    void list_rejectsUnknownSortField() {
        MvcTestResult sonuc = mvc.get().uri("/api/users").param("sort", "password,asc")
                .header(HttpHeaders.AUTHORIZATION, yonetici.bearer()).exchange();

        assertThat(sonuc).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat((String) oku(sonuc, "$.message"))
                .isEqualTo("Bu alana göre sıralanamaz; izin verilenler: createdAt, username");
    }

    @Test
    void list_pagesInDatabaseWithFixedQueryCount() {
        for (int i = 0; i < 20; i++) {
            users.create();
        }

        istatistik.setStatisticsEnabled(true);
        try (CapturedLogs hibernate = new CapturedLogs("org.hibernate")) {
            long kucukSayfa = sorguSayisi(2);
            long buyukSayfa = sorguSayisi(20);

            // Token sahibi, sayfa, sayım ve sayfadakilerin rolleri.
            assertThat(buyukSayfa).isEqualTo(kucukSayfa).isLessThanOrEqualTo(4);
            // HHH90003004: koleksiyon JOIN FETCH ile sayfalanınca Hibernate bellekte keser ve uyarır.
            assertThat(hibernate.messages()).noneMatch(kayit -> kayit.contains("HHH90003004")
                    || kayit.contains("applying in memory"));
        } finally {
            istatistik.setStatisticsEnabled(false);
        }
    }

    private long sorguSayisi(int boyut) {
        istatistik.clear();
        MvcTestResult sonuc = listele("size", "" + boyut);
        assertThat((List<?>) oku(sonuc, "$.content")).hasSize(boyut);
        return istatistik.getPrepareStatementCount();
    }

    private void ekle(String ad, boolean aktif) {
        islem.executeWithoutResult(durum -> kullaniciDeposu.save(
                new User(ad, "parola-kullanilmaz", ad + "@example.com", ad, aktif, Instant.now())));
    }

    /** @param parametreler sırayla ad, değer, ad, değer... */
    private MvcTestResult listele(String... parametreler) {
        var istek = mvc.get().uri("/api/users").header(HttpHeaders.AUTHORIZATION, yonetici.bearer());
        for (int i = 0; i < parametreler.length; i += 2) {
            istek.param(parametreler[i], parametreler[i + 1]);
        }
        MvcTestResult sonuc = istek.exchange();
        assertThat(sonuc).hasStatus(HttpStatus.OK);
        return sonuc;
    }

    private static <T> T oku(MvcTestResult sonuc, String yol) {
        try {
            return JsonPath.read(sonuc.getResponse().getContentAsString(StandardCharsets.UTF_8), yol);
        } catch (UnsupportedEncodingException hata) {
            throw new IllegalStateException(hata);
        }
    }
}
