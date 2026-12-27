---
id: hata-yonetimi
title: Hata Yönetimi
category: TECHNICAL
license: CC BY 4.0
origin: Yapay zekâ desteğiyle yazıldı, ekipten bir kişi (Ayberk) onayladı
---

# Hata Yönetimi

## Checked ve unchecked exception farkı
Java'da fırlatılabilen her şey `Throwable` sınıfından türer. Altında `Error` ve `Exception` dalları vardır. `Error`, `OutOfMemoryError` ve `StackOverflowError` gibi uygulamanın genellikle toparlayamayacağı durumlar içindir.

`RuntimeException` ve `Error` ile bunların alt sınıfları unchecked sayılır; derleyici yakalanmalarını ya da bildirilmelerini istemez. `NullPointerException` ve `IllegalArgumentException` buradadır. Geri kalan `Exception` türleri checked'dir: `IOException` ve `SQLException` ya `catch` ile yakalanır ya da metot imzasında `throws` ile bildirilir.

Checked exception, çağıranın makul bir şey yapabileceği ve programcı hatası olmayan durumlar için düşünülmüştür. Dosya bulunamadığında kullanıcıdan başka bir dosya istemek buna örnektir. Unchecked exception ise yanlış kullanım ya da iş kuralı ihlali için kullanılır.

Spring uygulamalarında iş kuralı hataları genellikle unchecked yazılır. İmzalar kirlenmez ve merkezi hata yakalayıcı işi devralır. İkinci bir neden de vardır: `@Transactional` varsayılan ayarda yalnız unchecked exception'da işlemi geri alır; checked exception fırlatılırsa o ana kadarki değişiklikler kaydedilir.

"Checked exception derleme sırasında oluşur" ifadesi yanlıştır. İkisi de çalışma sırasında oluşur; derleme sırasında yapılan yalnız denetimdir.

## try-with-resources kaynakları nasıl kapatır
`try-with-resources`, `AutoCloseable` uygulayan kaynakları blok bitince kendiliğinden kapatır. Blok normal bitse de exception ile çıksa da `close` çağrılır.

```java
try (Connection baglanti = veriKaynagi.getConnection();
     PreparedStatement sorgu = baglanti.prepareStatement(sql)) {
    sorgu.setLong(1, odaId);
    sorgu.executeUpdate();
}
```

Kaynaklar açılış sırasının tersine göre kapatılır; burada önce `sorgu`, sonra `baglanti` kapanır. Aynı ifadeye yazılan `catch` ve `finally` blokları kapatma bittikten sonra çalışır.

Eski yöntemde `finally` içinde `close` çağrılırdı. O yolda hem blok hem `close` hata verirse `close` hatası asıl hatayı ezer. `try-with-resources` ise bu durumda asıl hatayı fırlatır, kapatma hatasını ona bastırılmış (suppressed) hata olarak ekler; `getSuppressed()` ile okunur.

Kapatılmayan veritabanı bağlantısı bağlantı havuzuna dönmez. Havuzdaki bağlantılar tükenince yeni istekler bekler ve zaman aşımına uğrar. Hata kaynağından uzakta görüldüğü için bulması zordur.

Spring'in `JdbcClient` ve `JdbcTemplate` sınıfları kaynakları kendisi kapatır; istisnası `Stream` döndüren sorgulardır, bu stream `try-with-resources` ile kapatılır. Spring'in yönettiği bir `EntityManager` da elle kapatılmaz. `try-with-resources`, dosya akışı gibi kaynağı kodun kendisinin açtığı yerlerde gerekir.

## finally bloğunun çalışması ve tuzakları
`finally` bloğu, `try` bloğu normal bitse de exception ile çıksa da çalışır. `try` içinde `return` olsa bile önce `finally` yürütülür, sonra metot döner. İstisnaları azdır: `System.exit` çağrısı, JVM'in çökmesi ya da sürecin zorla sonlandırılması durumunda `finally` çalışmaz.

En tehlikeli kullanım `finally` içinde `return` yazmaktır:

```java
static int hesapla() {
    try {
        throw new IllegalStateException("hata");
    } finally {
        return 1; // hata kaybolur, metot 1 döndürür
    }
}
```

Bu kod derlenir ve exception sessizce yok olur. `finally` içinde yeni bir exception fırlatmak da benzer sonuç verir: ilk hata kaybolur, çağıran yalnız ikincisini görür. Bu nedenle `finally` bloğunda yalnız temizlik yapılır ve buradaki kod kendi hatasını yönetir.

`final`, `finally` ve `finalize` mülakatta sık karıştırılır. `final` değişkenin yeniden atanmasını, metodun ezilmesini ya da sınıftan türetilmesini engeller. `finally` temizlik bloğudur. `finalize` ise nesne toplanmadan önce çağrılması düşünülmüş eski bir metottur; Java 9'da kullanımı önerilmez (deprecated) ilan edilmiş, Java 18'de ileride kaldırılacaklar arasına alınmıştır.

`finally` en çok kilit bırakmakta gerekir: `kilit.lock()` çağrısından hemen sonra `try`, içinde iş, `finally` içinde `kilit.unlock()`. Kaynak kapatmak için ise `try-with-resources` tercih edilir.

## Özel exception sınıfı ne zaman yazılır
Uygulamaya özel exception sınıfı, çağıranın o hatayı diğerlerinden ayırması gerektiğinde yazılır. `OdaBulunamadiException` 404'e, `OdaDoluException` 409'a çevrilecekse iki ayrı sınıf anlamlıdır. Hatanın adı kodda da kayıtlarda da ne olduğunu söyler.

```java
public class OdaDoluException extends RuntimeException {
    private final long odaId;

    public OdaDoluException(long odaId) {
        super("Oda dolu: " + odaId);
        this.odaId = odaId;
    }

    public long odaId() {
        return odaId;
    }
}
```

Mesajda sorunu bulmaya yarayan bilgi (`odaId`) yer alır, parola ya da token yer almaz.

Hazır sınıf yeterliyse yenisi yazılmaz. Geçersiz parametre için `IllegalArgumentException`, nesnenin uygun durumda olmaması için `IllegalStateException` vardır.

Benzer hatalar ortak bir üst sınıfta toplanabilir. `IsKuraliException` adlı bir üst sınıf bir hata kodu taşırsa tek yakalayıcı metot hepsini işler. Her hata için ayrı sınıf açıp hiçbirini farklı ele almamak ise fazladan dosya üretir.

Exception normal akış için kullanılmaz. Kullanıcının var olup olmadığını öğrenmek için hata yakalamak yerine `Optional` dönen bir arama daha açık ve daha ucuzdur; exception oluşturulurken çağrı yığınının kaydedilmesi maliyetlidir.

## Nedeni koruyarak sarmalama
Sarmalama (exception wrapping ya da chaining), alt katmandaki hatayı üst katmanın diline çevirirken asıl nedeni saklamaktır. Servisi çağıran kodun `IOException` ayrıntısını bilmesi gerekmez, ama hatayı inceleyen kişinin gerekir.

```java
try {
    return dosyaDeposu.oku(anahtar);
} catch (IOException e) {
    throw new DosyaOkunamadiException("Dosya okunamadı: " + anahtar, e);
}
```

İkinci parametre olan `e`, neden (cause) olarak saklanır. Kayıtta çağrı yığınının altında `Caused by:` satırıyla görünür ve kodda `getCause()` ile alınır. `new DosyaOkunamadiException(e.getMessage())` yazmak ise asıl sınıfı ve satır numarasını kaybettirir; canlı ortamda sorunun yeri bulunamaz.

Sarmalamanın yararı katmanlar arasındaki bağı azaltmaktır. Dosya deposu yerel diskten bulut depolamaya geçerse servisin imzası değişmez. Spring de bunu yapar: `JdbcTemplate` içindeki `SQLException`'ı ve `@Repository` ile işaretli sınıflardaki JPA hatalarını `DataAccessException` ailesine çevirir. Benzersizlik kısıtı ihlali `DataIntegrityViolationException` olarak gelir.

Sarmalamak her zaman gerekli değildir. Yeni bir anlam ya da bağlam eklenmiyorsa hatayı olduğu gibi yukarı bırakmak daha iyidir. Her katmanda yeniden sarmak, beş `Caused by` satırından oluşan ve okunması zor kayıtlar üretir.

## Exception yakalarken yapılan hatalar
En ağır hata boş `catch` bloğudur. Hata yutulur, program yanlış durumla çalışmayı sürdürür ve sorun çok sonra, başka bir yerde görünür. Hatanın gerçekten önemsiz olduğu nadir durumda nedenini yazan bir yorum bırakılır.

Diğer yaygın hatalar:

- **`catch (Exception e)` ile her şeyi yakalamak.** Beklenen `IOException` ile birlikte `NullPointerException` gibi programcı hataları da gizlenir. Yalnız ele alınabilen tür yakalanır. En dıştaki genel yakalayıcı bunun istisnasıdır.
- **Hem kaydedip hem yeniden fırlatmak.** Aynı hata her katmanda bir kez yazılır ve kayıtlar şişer. Hata ya ele alınıp kaydedilir ya da yukarı bırakılır.
- **`e.printStackTrace()` kullanmak.** Çıktı kayıt düzeyine ve biçimine uymaz. `log.error("Davet gönderilemedi, odaId={}", odaId, e)` yazılır; SLF4J sondaki exception'ı çağrı yığınıyla birlikte kaydeder.
- **`InterruptedException`'ı yutmak.** Yakalayan kod ya hatayı yeniden fırlatır ya da `Thread.currentThread().interrupt()` ile kesilme bilgisini geri koyar; yoksa thread'in durdurulması gerektiği unutulur.

Servis metodunda exception'ı yakalayıp normal dönmek `@Transactional` davranışını da etkiler. Hata metodun dışına çıkmadığı için Spring işlemi geri almaz, yarım kalmış değişiklikler kaydedilebilir. Yakalanan unchecked hata, aynı transaction'a katılan başka bir bean'in `@Transactional` metodundan geldiyse sonuç farklıdır: transaction geri alınacak diye işaretlenmiştir, dış metot normal dönse de commit sırasında `UnexpectedRollbackException` oluşur.

## REST API'de hata yanıtı tasarımı
İyi bir REST hata yanıtı üç soruyu cevaplar: ne tür bir hata oldu, istemci ne yapabilir, sunucuda bu olay nasıl bulunur. Durum kodu ilk soruyu, gövde diğer ikisini karşılar.

RFC 9457 bunun için ortak bir JSON biçimi tanımlar ve içerik türünü `application/problem+json` olarak belirler. Spring bu yapıyı `ProblemDetail` sınıfıyla destekler:

```json
{
  "type": "https://api.example.com/hatalar/oda-dolu",
  "title": "Oda dolu",
  "status": 409,
  "detail": "Odada boş yer kalmadı.",
  "instance": "/api/rooms/42/members"
}
```

Standart ek alanlara izin verir; doğrulama hatalarının listesi ya da istek kimliği (request id) eklenebilir.

Bütün uçların aynı biçimi kullanması önemlidir, çünkü istemci tek bir hata işleyici yazar. İstemcinin `detail` metnine bakarak karar vermesi doğru değildir; metin değişebilir, bunun için `type` ya da sabit bir hata kodu kullanılır.

Başarısız bir işlemde 200 dönüp gövdeye `"success": false` yazmak kötü bir tasarımdır. İzleme araçları ve HTTP istemcileri bunu başarı sayar. Beklenmeyen hatada istemciye genel bir 500 mesajı verilir; çağrı yığını, SQL metni ve sınıf adları yalnız sunucu kaydında kalır.

## @RestControllerAdvice ile merkezi hata yönetimi
Spring MVC'de `@RestControllerAdvice` ile işaretlenen sınıf, controller'lardan çıkan exception'ları tek yerde yanıta çevirir. Her controller metoduna `try-catch` yazmak gerekmez.

```java
@RestControllerAdvice
class HataYakalayici extends ResponseEntityExceptionHandler {

    @ExceptionHandler(OdaDoluException.class)
    ProblemDetail odaDolu(OdaDoluException e) {
        return ProblemDetail.forStatusAndDetail(
            HttpStatus.CONFLICT, "Odada boş yer kalmadı.");
    }
}
```

Aynı sınıfta bir exception için birden çok uygun metot varsa Spring en yakın türü seçer; `OdaDoluException` için yazılan metot, `Exception` için yazılandan önce gelir. Birden çok `@RestControllerAdvice` sınıfı varsa önce sınıfların sırasına (`@Order`) bakılır; önce gelen sınıftaki genel `Exception` metodu, sonraki sınıftaki özel metodu devre dışı bırakır.

Genel `Exception` metodu hatayı çağrı yığınıyla kaydeder ve istemciye ayrıntısız bir 500 döndürür. Tek başına bırakılırsa Spring MVC'nin kendi hatalarını da yakalar; bilinmeyen adres 404, desteklenmeyen metot 405, bozuk JSON 400 yerine 500 döner. Örnekteki gibi `ResponseEntityExceptionHandler` sınıfından türemek bunu önler: bu hatalar doğru kodla ve aynı biçimde döner.

Bu sınıf yalnız Spring MVC'nin işlediği isteklerdeki hataları görür. Spring Security filtre zincirinde oluşan 401 ve 403 yanıtları controller'dan önce üretilir; onların biçimi `AuthenticationEntryPoint` ve `AccessDeniedHandler` ile ayarlanır. `@PreAuthorize` denetiminden gelen `AccessDeniedException` ise controller çağrısı sırasında oluşur; genel `Exception` metodu onu da tutarsa 403 yerine 500 döner. Bu yüzden `AccessDeniedException` için ayrı bir metot yazılır ve hata yeniden fırlatılır; böylece Spring Security, giriş noktası buna göre ayarlandıysa giriş yapmamış kullanıcıya 401, yetkisi olmayana 403 döndürebilir.

## Girdi doğrulama hataları nasıl ele alınır
İstek gövdesindeki alanlar Bean Validation (Jakarta Validation) ek açıklamalarıyla denetlenir ve controller parametresine `@Valid` yazılır:

```java
record OdaIstegi(
    @NotBlank @Size(max = 60) String ad,
    @Min(2) @Max(10) int kapasite) {}

@PostMapping("/rooms")
OdaYaniti olustur(@Valid @RequestBody OdaIstegi istek) { ... }
```

Kural bozulursa bu metot hiç çalışmaz, Spring `MethodArgumentNotValidException` fırlatır ve varsayılan yanıt 400 olur. Parametreden hemen sonra `BindingResult` yazılırsa hata fırlatılmaz, metot çalışır ve sonucu kendisi denetler. Projede genel bir `Exception` yakalayıcısı varsa ve bu hata ayrıca ele alınmıyorsa yanıt 400 yerine 500 olur. Yanıta hangi alanın neden reddedildiğini eklemek istemciye yardım eder; bütün hatalar tek seferde döndürülür ki kullanıcı formu defalarca göndermesin.

`@Valid` unutulursa DTO'daki kısıtlar sessizce atlanır; sık yapılan bir hatadır. Spring Boot'ta ayrıca `spring-boot-starter-validation` bağımlılığı gerekir. `@NotNull` boş metni kabul eder, `@NotBlank` ise `null`, boş ve yalnız boşluktan oluşan metni reddeder.

Biçim denetimi ile iş kuralı ayrı tutulur. "Ad boş olamaz" isteğe bakılarak anlaşılır ve DTO'da denetlenir. "Oda dolu" ya da "bu ad alınmış" veritabanındaki duruma bağlıdır, servis katmanında denetlenir ve 409 gibi farklı bir kodla döner.

Tarayıcıdaki form denetimi kullanıcıya kolaylık sağlar, güvenlik sağlamaz. İstek `curl` ile doğrudan gönderilebildiği için sunucu her kuralı yeniden denetler.

## Hata kaydında neler yer almaz
Hata kaydı (log) sorunu bulmaya yetecek bilgiyi taşır, ama ele geçirildiğinde zarar verecek veriyi taşımaz. Kayıtlar genellikle merkezi bir sisteme akar, uzun süre saklanır ve veritabanından daha çok kişi tarafından görülür.

Kayda yazılmaması gerekenler:

- Parolalar, hatalı girilmiş olsa bile. Yanlış girilen parola doğrusuna çok benzeyebilir ya da kullanıcının başka bir sitedeki parolası olabilir.
- Erişim token'ları, oturum kimlikleri, API anahtarları ve veritabanı bağlantı bilgileri.
- Kart numarası, sağlık bilgisi ve kimlik numarası gibi kişisel veriler.
- Parola ya da token içerebilen istek gövdesinin ve `Authorization` başlığının tamamı.

Yazılması yararlı olanlar: zaman, istek kimliği, kullanıcının iç `id` değeri, işlem adı, ilgili kaydın `id`'si ve exception'ın kendisi. Exception mesajı da kişisel veri taşıyabilir; MySQL'in benzersizlik hatası tekrar eden değeri, örneğin bir e-posta adresini, mesaja yazar.

DTO'yu olduğu gibi yazmak gizli bir tuzaktır. `record` türünün ürettiği `toString` bütün alanları basar; `log.info("Giriş: {}", girisIstegi)` satırı parolayı kayda geçirir.

Düzeyler de anlam taşır. Kullanıcının hatalı girdisi `ERROR` değildir, uyarı sistemini gereksiz çaldırır. `ERROR` birinin bakması gereken durumlar içindir. Kullanıcıdan gelen metin satır sonu karakterlerinden arındırılmalıdır; yoksa saldırgan sahte bir kayıt satırı ekleyebilir (log injection).
