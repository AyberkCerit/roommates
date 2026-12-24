package com.roommates.room;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.UnsupportedEncodingException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import jakarta.persistence.EntityManagerFactory;

import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.context.ApplicationContext;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.assertj.MvcTestResult;

import com.jayway.jsonpath.JsonPath;
import com.roommates.support.AbstractIT;
import com.roommates.support.TestUsers.TestUser;

class RoomListIT extends AbstractIT {
    private Statistics istatistik;

    private TestUser kullanici;
    /** Bu testin odalarını diğer testlerinkinden ayıran ad parçası. */
    private String etiket;

    @BeforeEach
    void hazirla(ApplicationContext baglam) {
        istatistik = baglam.getBean(EntityManagerFactory.class).unwrap(SessionFactory.class).getStatistics();
        kullanici = users.create();
        etiket = "t" + UUID.randomUUID().toString().substring(0, 8);
    }

    @Test
    void list_paginates() {
        // Ad ve zaman aynı: sayfaları yalnız id eşitlik bozucusu ayırır.
        Instant an = Instant.parse("2026-01-01T10:00:00Z");
        for (int i = 0; i < 25; i++) {
            odaEkle(etiket, RoomType.WATCH, an, kullanici);
        }

        for (String sort : new String[] {"createdAt,desc", "name,asc"}) {
            List<Integer> hepsi = new ArrayList<>();
            int[] beklenen = {10, 10, 5};
            for (int sayfa = 0; sayfa < 3; sayfa++) {
                MvcTestResult sonuc = listele("q", etiket, "size", "10", "page", "" + sayfa, "sort", sort);
                assertThat(sonuc).hasStatus(HttpStatus.OK);
                assertThat((Integer) oku(sonuc, "$.page")).isEqualTo(sayfa);
                assertThat((Integer) oku(sonuc, "$.size")).isEqualTo(10);
                assertThat((Integer) oku(sonuc, "$.totalElements")).isEqualTo(25);
                assertThat((Integer) oku(sonuc, "$.totalPages")).isEqualTo(3);
                List<Integer> idler = oku(sonuc, "$.content[*].id");
                assertThat(idler).hasSize(beklenen[sayfa]);
                hepsi.addAll(idler);
            }
            assertThat(hepsi).doesNotHaveDuplicates().hasSize(25);
        }
    }

    @Test
    void list_defaultsToNewestFirstAndSortsByName() {
        odaEkle(etiket + " b", RoomType.WATCH, Instant.parse("2026-01-01T10:00:00Z"), kullanici);
        odaEkle(etiket + " c", RoomType.STUDY, Instant.parse("2026-01-03T10:00:00Z"), kullanici);
        odaEkle(etiket + " a", RoomType.WATCH, Instant.parse("2026-01-02T10:00:00Z"), kullanici);

        MvcTestResult varsayilan = listele("q", etiket);
        assertThat((Integer) oku(varsayilan, "$.page")).isZero();
        assertThat((Integer) oku(varsayilan, "$.size")).isEqualTo(20);
        assertThat(adlar(varsayilan)).containsExactly(etiket + " c", etiket + " a", etiket + " b");
        assertThat(adlar(listele("q", etiket, "sort", "name,asc")))
                .containsExactly(etiket + " a", etiket + " b", etiket + " c");
        // Var olan filtreler aramayla birlikte çalışır.
        assertThat(adlar(listele("q", etiket, "type", "WATCH", "visibility", "PUBLIC", "sort", "name,desc")))
                .containsExactly(etiket + " b", etiket + " a");
        assertThat(adlar(listele("q", etiket, "visibility", "PRIVATE"))).isEmpty();
    }

    @Test
    void list_searchByName() {
        Instant an = Instant.parse("2026-01-01T10:00:00Z");
        odaEkle(etiket + "Film Gecesi", RoomType.WATCH, an, kullanici);
        odaEkle("Ders " + etiket + "film", RoomType.STUDY, an, kullanici);
        odaEkle(etiket + " ders", RoomType.STUDY, an, kullanici);

        assertThat(adlar(listele("q", etiket.toUpperCase() + "fILM")))
                .containsExactlyInAnyOrder(etiket + "Film Gecesi", "Ders " + etiket + "film");
    }

    @ParameterizedTest
    @CsvSource({"%", "_", "!", "\\"})
    void list_searchTreatsWildcardsAsOrdinaryCharacters(String karakter) {
        Instant an = Instant.parse("2026-01-01T10:00:00Z");
        odaEkle(etiket + "a" + karakter + "b", RoomType.WATCH, an, kullanici);
        odaEkle(etiket + "axb", RoomType.WATCH, an, kullanici);

        assertThat(adlar(listele("q", etiket + "a" + karakter))).containsExactly(etiket + "a" + karakter + "b");
        List<String> tekKarakterle = adlar(listele("q", karakter, "size", "100"));
        assertThat(tekKarakterle).isNotEmpty().allMatch(ad -> ad.contains(karakter));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "size|0|size 1 ile 100 arasında olmalı",
            "size|101|size 1 ile 100 arasında olmalı",
            "page|-1|page 0 veya daha büyük olmalı",
            "page|2147483647|page çok büyük",
            "page|abc|page parametresi geçersiz",
            "size|abc|size parametresi geçersiz",
            "sort|password,asc|Bu alana göre sıralanamaz; izin verilenler: createdAt, name",
            "sort|name,yukari|sort biçimi alan,asc veya alan,desc olmalı"
    })
    void list_invalidPage(String parametre, String deger, String mesaj) {
        MvcTestResult sonuc = listele(parametre, deger);

        assertThat(sonuc).hasStatus(HttpStatus.BAD_REQUEST);
        assertThat((Integer) oku(sonuc, "$.status")).isEqualTo(400);
        assertThat((String) oku(sonuc, "$.message")).isEqualTo(mesaj);
        assertThat((String) oku(sonuc, "$.path")).isEqualTo("/api/rooms");
    }

    @Test
    void list_hasNoNPlusOne() {
        // Sahipler farklı olmalı; aynı sahip bir kez yüklenip N+1'i gizlerdi. İsteyen her odanın üyesidir.
        for (int i = 0; i < 20; i++) {
            Long oda = odaEkle(etiket + i, RoomType.WATCH, Instant.parse("2026-01-01T10:00:00Z"), users.create());
            rooms.addMember(oda, kullanici, RoomRole.MEMBER);
        }

        // Token sahibi, sayfa, toplam, üye sayıları ve roller: sayfa boyundan bağımsız beş sorgu.
        assertThat(sorguSayisi(1)).isEqualTo(5);
        assertThat(sorguSayisi(5)).isEqualTo(5);
        assertThat(sorguSayisi(20)).isEqualTo(5);
    }

    @Test
    void list_showsMemberCountAndOwnRolePerRoom() {
        Instant an = Instant.parse("2026-01-01T10:00:00Z");
        Long benim = odaEkle(etiket + " a", RoomType.WATCH, an, kullanici);
        rooms.addMember(benim, users.create(), RoomRole.MEMBER);
        rooms.addMember(benim, users.create(), RoomRole.MODERATOR);
        Long moderatorOldugum = odaEkle(etiket + " b", RoomType.WATCH, an, users.create());
        rooms.addMember(moderatorOldugum, kullanici, RoomRole.MODERATOR);
        odaEkle(etiket + " c", RoomType.WATCH, an, users.create());

        MvcTestResult sonuc = listele("q", etiket, "sort", "name,asc");

        assertThat(sonuc).hasStatus(HttpStatus.OK);
        assertThat((List<Integer>) oku(sonuc, "$.content[*].memberCount")).containsExactly(3, 2, 1);
        assertThat((List<String>) oku(sonuc, "$.content[*].myRole")).containsExactly("OWNER", "MODERATOR", null);
    }

    private long sorguSayisi(int sayfaBoyu) {
        istatistik.setStatisticsEnabled(true);
        try {
            istatistik.clear();
            MvcTestResult sonuc = listele("q", etiket, "size", "" + sayfaBoyu);

            assertThat((List<?>) oku(sonuc, "$.content")).hasSize(sayfaBoyu);
            return istatistik.getPrepareStatementCount();
        } finally {
            istatistik.setStatisticsEnabled(false);
        }
    }

    private Long odaEkle(String ad, RoomType tur, Instant olusturma, TestUser sahip) {
        return rooms.create(ad, sahip, tur, RoomVisibility.PUBLIC, 4, olusturma);
    }

    /** @param parametreler sırayla ad, değer, ad, değer... */
    private MvcTestResult listele(String... parametreler) {
        var istek = mvc.get().uri("/api/rooms").header(HttpHeaders.AUTHORIZATION, kullanici.bearer());
        for (int i = 0; i < parametreler.length; i += 2) {
            istek.param(parametreler[i], parametreler[i + 1]);
        }
        return istek.exchange();
    }

    private List<String> adlar(MvcTestResult sonuc) {
        assertThat(sonuc).hasStatus(HttpStatus.OK);
        return oku(sonuc, "$.content[*].name");
    }

    private static <T> T oku(MvcTestResult sonuc, String yol) {
        try {
            return JsonPath.read(sonuc.getResponse().getContentAsString(StandardCharsets.UTF_8), yol);
        } catch (UnsupportedEncodingException hata) {
            throw new IllegalStateException(hata);
        }
    }
}
