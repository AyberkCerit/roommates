---
id: test
title: Yazılım Testi
category: TECHNICAL
license: CC BY 4.0
origin: Yapay zekâ desteğiyle yazıldı, ekipten bir kişi (Ayberk) onayladı
---

# Yazılım Testi

## Birim testi ve entegrasyon testi farkı
Birim testi (unit test) küçük bir kod parçasını, genellikle bir sınıfı, dış sistemlerden ayırarak sınar. Veritabanı, ağ ve Spring kapsayıcısı yoktur; milisaniyeler sürer. Entegrasyon testi (integration test) parçaların birlikte çalıştığını sınar: SQL sorgusu gerçek veritabanında çalışıyor mu, JSON doğru çevriliyor mu, güvenlik kuralı isteği durduruyor mu.

Oda kapasitesi kuralı birim testine uygundur: dolu odaya üye ekleyince `OdaDoluException` beklenir. `@Transactional`, benzersizlik kısıtı ya da JPQL sorgusu birim testiyle sınanamaz, çünkü davranışın kendisi çerçevede ve veritabanındadır.

Test piramidi, çok sayıda hızlı birim testi, daha az entegrasyon testi ve çok az uçtan uca test önerir. Bir kural değil, maliyet dengesidir: uçtan uca test gerçeğe en yakın olandır, ama yavaştır ve bozulduğunda nedeni zor bulunur. İş mantığı az, veritabanı işi çok olan bir CRUD uygulamasında entegrasyon testlerinin payı daha büyük olabilir.

Maven projelerinde yaygın düzen, `*Test` sınıflarını Surefire ile `test` aşamasında, `*IT` sınıflarını Failsafe ile `mvn verify` sırasında çalıştırmaktır. Böylece geliştirici hızlı testleri sık çalıştırır, yavaş olanlar paketlemeden sonra çalışır.

`@SpringBootTest` ile bütün uygulamayı ayağa kaldıran bir test, tek sınıfa baksa da birim testi değildir.

## Test dublörleri: stub, mock, fake ve spy
Test dublörü (test double), testte gerçek bağımlılığın yerine konan nesnelerin ortak adıdır. Türleri amaçlarına göre ayrılır:

- **Dummy:** Yalnız parametreyi doldurur, kullanılmaz.
- **Stub:** Hazır cevap verir. `findById(42)` çağrılınca belirlenen odayı döndürür.
- **Fake:** Çalışan ama basitleştirilmiş uygulamadır. `HashMap` kullanan bellek içi depo örnektir.
- **Spy:** Nasıl çağrıldığını kaydeder. Mockito'daki `spy` ise gerçek nesnenin bir kopyası üzerinde çalışır, seçilen metotları değiştirilebilir.
- **Mock:** Beklenen çağrılar üzerinden doğrulama yapılır: "davet e-postası bir kez gönderildi".

```java
OdaDeposu depo = mock(OdaDeposu.class);
when(depo.findById(42L)).thenReturn(Optional.of(doluOda));

assertThrows(OdaDoluException.class, () -> servis.katil(42L, 7L));
verify(depo, never()).save(any());
```

Stub ile durum, mock ile etkileşim sınanır. Sonuç değere bakılarak anlaşılıyorsa durum testi tercih edilir. Her çağrıyı `verify` ile sınamak testi kodun iç yapısına bağlar; davranış aynı kalsa da küçük bir düzenleme testleri kırar.

Değer nesneleri ve basit DTO'lar taklit edilmez, gerçeği kullanılır. `EntityManager` gibi bize ait olmayan karmaşık bir arayüzü taklit etmek de yanıltır: test geçer, sorgu gerçek veritabanında hata verebilir.

Spring bağlamındaki bir bean'i değiştirmek için `@MockitoBean` kullanılır. Eski `@MockBean`, Spring Boot 4'te kaldırılmıştır.

## Neyi test etmeli
Testin değeri, bozulduğunda zarar verecek davranışı yakalamasındadır. Öncelik karar veren koddadır: iş kuralları, koşullar, hesaplar, yetki denetimleri ve hata yolları.

"Odaya en çok beş kişi katılabilir" kuralı için iyi bir liste şöyledir:

- Dört üye varken katılım başarılı olur (sınırın hemen altı).
- Beş üye varken `OdaDoluException` oluşur (sınırın kendisi).
- Zaten üye olan kişi ikinci kez eklenmez.
- Oda yoksa uygun hata döner.
- Giriş yapmamış kullanıcı reddedilir (API böyle ayarlandıysa 401).
- Son boş yer için aynı anda gelen iki istekten yalnız biri başarılı olur (gerçek veritabanıyla).

Hatalar çoğunlukla sınır değerlerde çıkar: sıfır, bir, en büyük değer, boş liste, `null`, gün dönümü. Yalnız başarılı yolu sınamak en yaygın eksikliktir.

Test yazılmasına gerek olmayan yerler de vardır: `get` ve `set` metotları, çerçevenin kendi davranışı, yalnız başka metodu çağıran satırlar.

Bir hata bulunduğunda önce onu yeniden üreten test yazılır, sonra kod düzeltilir. Test düzeltmeden önce kırmızı olmalıdır; aksi hâlde hatayı yakaladığı kanıtlanmış olmaz. Bu test aynı hatanın geri gelmesini de önler (regression test).

Test adı davranışı söyler: `katil_odaDoluysa_hataVerir`, `test1` adından çok daha yararlıdır.

## İyi bir testin yapısı
Okunaklı bir test üç bölümden oluşur: hazırlık (Arrange), eylem (Act) ve doğrulama (Assert). Aynı düzen Given, When, Then adıyla da anılır.

```java
@Test
void uyeEkle_odaDoluysa_hataVerir() {
    // Arrange
    Oda oda = new Oda(2);
    oda.uyeEkle(new Uye("Ali"));
    oda.uyeEkle(new Uye("Ayşe"));

    // Act + Assert
    assertThrows(OdaDoluException.class,
        () -> oda.uyeEkle(new Uye("Can")));
    assertEquals(2, oda.uyeler().size());
}
```

İkinci doğrulama önemlidir: hata oluşmakla kalmaz, odanın durumu da değişmemiştir.

İyi bir testin özellikleri şunlardır. Hızlıdır, sık çalıştırılır. Bağımsızdır, başka testin bıraktığı veriye ya da çalışma sırasına güvenmez. Tekrarlanabilirdir, her makinede aynı sonucu verir. Sonucu kendisi doğrular; konsola yazıp gözle bakmak test değildir.

Bir test tek davranışı sınar. Bu, tek `assert` satırı anlamına gelmez; aynı davranışı anlatan birkaç doğrulama yan yana durabilir.

Test içinde `if` ve döngü bulunması şüphelidir, testin kendisi hatalı olabilir. Aynı test farklı değerlerle çalışacaksa JUnit'in `@ParameterizedTest` özelliği kullanılır. Hazırlık bölümü çok uzuyorsa sınanan sınıf büyük olasılıkla fazla iş yapmaktadır.

## MockMvc ile controller testi
MockMvc, Spring MVC isteklerini gerçek bir HTTP sunucusu açmadan işler. İstek ve yanıt nesneleri taklittir, ama adres eşleme, JSON dönüşümü, `@Valid` denetimi ve hata yakalayıcılar gerçekten çalışır. Controller metodunu doğrudan çağıran birim testi bunların hiçbirini sınamaz.

```java
@WebMvcTest(OdaController.class)
class OdaControllerTest {
    @Autowired MockMvc mockMvc;
    @MockitoBean OdaServisi servis;

    @Test
    void ad_bossa_400() throws Exception {
        mockMvc.perform(post("/api/rooms")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"ad\": \"\", \"kapasite\": 4}"))
            .andExpect(status().isBadRequest());
    }
}
```

`@WebMvcTest` yalnız web katmanını yükler: controller'lar, `@ControllerAdvice` sınıfları, filtreler. Servis ve depo bean'leri yüklenmez, bu yüzden servis `@MockitoBean` ile verilir. Bütün uygulamayla çalışmak için `@SpringBootTest` ve `@AutoConfigureMockMvc` birlikte kullanılır.

`@WebMvcTest`, `@Configuration` sınıflarını taramaz. Projede Spring Security varsa ve kendi güvenlik kuralları sınanacaksa güvenlik ayarı `@Import(GuvenlikAyari.class)` ile eklenir; yoksa Spring Boot'un varsayılan güvenlik ayarı sınanmış olur. Varsayılan ayarda örnekteki istek, test kullanıcısı ve CSRF token'ı eklenmezse 400 yerine 401 ya da 403 alır.

Bu testlerde sınanacak şeyler durum kodu, yanıtın JSON alanları, doğrulama kuralları ve güvenlik ayarı yüklendiyse yetkisiz isteğin reddedilmesidir. İş kuralının ayrıntısı servis testine bırakılır.

Sınırları vardır. Gerçek ağ ve sunucu olmadığı için sunucu ayarları, gerçek bağlantı davranışı ve sunucunun hata sayfaları sınanmaz. Bunlar için `@SpringBootTest(webEnvironment = RANDOM_PORT)` ile gerçek sunucu açılır. MockMvc testinde güvenlik filtrelerini kapatmak, 401 ve 403 hatalarının canlıda fark edilmesine yol açabilir.

## Testcontainers ile gerçek veritabanı
Testcontainers, test sırasında Docker container'ı başlatıp test bitince kaldıran bir kütüphanedir. İmaj etiketi canlıdaki sürümle aynı seçilirse test, gerçekte kullanılan veritabanıyla çalışır.

```java
@SpringBootTest
@Testcontainers
class UyelikDeposuIT {
    @Container
    @ServiceConnection
    static MySQLContainer mysql = new MySQLContainer("mysql:8.4");
}
```

`@ServiceConnection`, container'ın adresini ve parolasını Spring Boot'a verir; bağlantı ayarını elle yazmak gerekmez. Alan `static` olduğu için container sınıftaki testler arasında paylaşılır. `@ServiceConnection` yazılan alan `static` olmak zorundadır, yoksa test hata verip başlamaz. `@ServiceConnection` kullanılmayan düz bir `@Container` alanı `static` değilse her test metodu için yeni container açılır.

H2 gibi bellek içi bir veritabanı daha hızlıdır, ama aynı veritabanı değildir. MySQL'e özgü SQL, kilit davranışı, yalıtım seviyesi, metin karşılaştırma kuralları ve migration dosyaları farklı sonuç verebilir. "Testte geçti, canlıda patladı" durumunun bilinen nedenlerinden biridir. `SELECT ... FOR UPDATE` ya da benzersizlik kısıtı sınanıyorsa gerçek veritabanı gerekir.

Bedelleri şunlardır: Docker gereklidir, ilk çalıştırmada imaj indirilir, başlatma birkaç saniye sürer. Örnekteki container, test sınıfı bitince durdurulur. Sınıflar arasında paylaşmak için container bir `@TestConfiguration` sınıfında `@Bean` olarak tanımlanır ve testlere `@Import` ile eklenir; aynı Spring bağlamını kullanan sınıflar boyunca açık kalır. Paylaşılan veritabanında testler birbirinin verisini görebilir; her test kendi verisini üretir ya da başta tabloları temizler. İmaj sürümü `latest` yazılmaz, yoksa test bir gün nedensiz bozulabilir.

## @Transactional testlerin gizlediği hatalar
Spring'de test metoduna ya da sınıfına `@Transactional` yazılırsa test bir transaction içinde çalışır ve varsayılan olarak sonunda geri alınır (rollback). Veritabanı temiz kalır, sonraki test etkilenmez. Kullanışlıdır, ama üç tür hatayı gizleyebilir.

**Flush yapılmaması.** Transaction commit edilmediği için bekleyen değişiklikler veritabanına hiç gönderilmeyebilir. Örneğin bekleyen bir `UPDATE`'in yol açacağı `UNIQUE` ihlali görünmez ve test yanlışlıkla geçer. Çözüm, doğrulamadan önce `entityManager.flush()` çağırmaktır.

**Bağlamın açık kalması.** Kalıcılık bağlamı test boyunca yaşar. Canlıda transaction bittikten sonra okunduğu için `LazyInitializationException` verebilecek bir ilişki testte sorunsuz okunur. Ayrıca `find`, veritabanı yerine bağlamdaki nesneyi döndürür. Kaydın gerçekten yazıldığını görmek için önce `entityManager.flush()`, sonra `entityManager.clear()` çağrılır; yalnız `clear()` çağrılırsa gönderilmemiş değişiklikler kaybolur.

**Eksik `@Transactional`.** Servis metodunda ek açıklama unutulmuşsa test kendi transaction'ını sağladığı için hata görülmez.

Geri alma yalnız testin thread'indeki transaction için geçerlidir. `RANDOM_PORT` ile gerçek sunucuya HTTP isteği gönderilirse iş başka thread'de ve başka transaction'da yapılır, kayıtlar kalır. `REQUIRES_NEW` ile açılan transaction da geri alınmaz.

Commit sonrası çalışan olaylar, kilit ve eşzamanlılık sınanıyorsa test `@Transactional` yapılmaz; veri elle temizlenir. Basit depo sorgularında ise `@Transactional` test yeterlidir.

## Kararsız (flaky) testler
Kararsız test (flaky test), kod değişmediği hâlde bazen geçen bazen kalan testtir. Asıl zararı güveni yok etmesidir: ekip kırmızı sonucu "yine o test" diye geçmeye başlar ve gerçek hatayı da kaçırır.

Yaygın nedenler ve çözümleri:

- **Saat:** `Instant.now()` kullanan kod gece yarısında ya da yavaş makinede farklı davranır. `Clock` enjekte edilir, testte `Clock.fixed(...)` verilir.
- **Sabit bekleme:** `Thread.sleep(500)` hızlı makinede boşa bekletir, yavaşta yetmeyebilir. Koşul sağlanana kadar üst sınırla bekleyen bir araç, örneğin Awaitility kullanılır.
- **Paylaşılan veri:** Testler aynı kullanıcı adını eklerse sıra değişince çakışır. Her test benzersiz veri üretir.
- **Sıralamaya güvenmek:** `ORDER BY` olmayan sorgunun ya da `HashSet`'in sırası garanti değildir. Sorguya sıra eklenir ya da sırasız karşılaştırma yapılır.
- **Dış servis:** Gerçek bir API'ye giden test ağ sorununda kalır. Yerine taklit sunucu konur.
- **Sabit port:** Port doluysa test başlamaz, rastgele port seçilir.

Testi otomatik olarak üç kez denemek belirtiyi gizler. Neden hemen bulunamıyorsa test geçici olarak ayrılır, kaydı açılır ve bir sahibi olur. Kararsızlık bazen testte değil kodda, gerçek bir yarış durumundadır; silmeden önce bu olasılık incelenir.

## Önce test yazmak (TDD)
Test güdümlü geliştirme (test-driven development, TDD) üç adımlı kısa bir döngüdür:

1. **Kırmızı:** Henüz olmayan davranış için test yazılır ve başarısız olduğu görülür.
2. **Yeşil:** Testi geçirecek en basit kod yazılır.
3. **Düzenleme (refactor):** Davranış değiştirilmeden kod temizlenir, testler yeşil kalır.

Testin önce kırmızı görülmesi atlanmaz. Hiç başarısız olmamış bir test, yanlış şeyi sınıyor ya da hiçbir şeyi sınamıyor olabilir.

Örnek: "Davet kodunun süresi dolmuşsa katılım reddedilir" kuralı. Önce saati sabitleyen ve süresi geçmiş kodla `DavetSuresiDolduException` bekleyen test yazılır. Sonra servise tek koşul eklenir. Ardından tam bitiş anında ne olacağı sorusu ikinci bir testi getirir.

Kazancı tasarıma etkisidir: test önce yazılınca sınıf dışarıdan nasıl kullanılacağı düşünülerek kurulur. Bağımlılıkları kurucudan almak kendiliğinden gerekir.

TDD her işe uymaz. Ne istendiği belli değilken yapılan deneme kodunda, görsel düzende ya da tanınmayan bir kütüphaneyi öğrenirken önce denemek daha verimlidir; test sonra eklenir. "Önce test yazmak zaman kaybıdır" ve "TDD kullanmayan kötü geliştiricidir" cevaplarının ikisi de aşırıdır. İş kuralı ve hata düzeltmesi, yöntemin en çok kazandırdığı yerlerdir.

## Test kapsamı neyi gösterir
Test kapsamı (code coverage), testler çalışırken kodun ne kadarının yürütüldüğünü ölçer. Satır kapsamı (line coverage) çalışan satırları, dal kapsamı (branch coverage) koşulların iki yönünün de denenip denenmediğini sayar. Java'da JaCoCo yaygın bir araçtır.

Kapsam bir satırın çalıştığını gösterir, doğru çalıştığını göstermez:

```java
@Test
void hesapla() {
    servis.indirimHesapla(100); // assert yok, kapsam yine artar
}
```

Bu nedenle yüzde 90 kapsam kaliteyi kanıtlamaz. Düşük kapsam ise bilgi vericidir: hiç sınanmamış yerleri gösterir. Ölçümü en iyi kullanma biçimi, raporda kırmızı kalan yerlere bakıp "burada karar veren kod var mı" diye sormaktır.

Sayıyı hedef yapmak ters teper. Yüzde 100 zorunluluğu, `get` metotlarını sınayan ve değeri olmayan testler ürettirir. Daha makul bir yaklaşım, yeni yazılan kodda kapsamın düşmemesini istemek ve iş kurallarının bulunduğu sınıflarda dal kapsamına bakmaktır.

Testlerin gerçekten hata yakalayıp yakalamadığını mutasyon testi (mutation testing) ölçer. PIT gibi bir araç kodda küçük değişiklikler yapar, örneğin `<` işaretini `<=` yapar; hiçbir test bozulmazsa o davranış büyük olasılıkla sınanmıyordur; davranışı hiç değiştirmeyen (eşdeğer) değişiklikler bunun istisnasıdır. Yavaş olduğu için genellikle kritik paketlerle sınırlanır.
