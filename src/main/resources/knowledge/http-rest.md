---
id: http-rest
title: HTTP ve REST
category: TECHNICAL
license: CC BY 4.0
origin: Yapay zekâ desteğiyle yazıldı, ekipten bir kişi (Ayberk) onayladı
---

# HTTP ve REST

## HTTP metotları: güvenli ve idempotent olma
HTTP metotları iki özelliğe göre sınıflanır. Güvenli (safe) metot sunucudaki durumu değiştirmek için kullanılmaz: `GET`, `HEAD`, `OPTIONS` ve `TRACE` böyledir. Idempotent metot, aynı istek bir kez de on kez de gönderilse sunucuda aynı etkiyi hedefler: güvenli metotların tamamı ile `PUT` ve `DELETE` idempotent'tir. `POST` ve `PATCH` için böyle bir garanti yoktur.

Bu ayrım yeniden denemede işe yarar. İstemci `PUT /rooms/42` gönderip yanıt alamadan bağlantı koparsa isteği tekrar gönderebilir. `POST /rooms` isteğini körlemesine tekrarlamak ise iki oda oluşturabilir.

Idempotent olmak, yanıtın her seferinde aynı olması demek değildir. İlk `DELETE /rooms/42` 204, ikincisi 404 dönebilir; sunucudaki sonuç yine aynıdır: oda yoktur. Sunucunun her isteği günlüğe (log) yazması gibi yan etkiler de bu özelliği bozmaz.

`GET` ile veri değiştirmek ciddi bir hatadır. `GET /rooms/42/delete` gibi bir adres, sayfadaki bağlantıları önceden yükleyen tarayıcı ya da arama robotu tarafından açılabilir ve oda silinir.

`PATCH`'in idempotent olup olmadığı gönderilen içeriğe bağlıdır. "Adı Fizik yap" tekrarlanabilir, "kapasiteyi 1 artır" tekrarlanınca farklı sonuç verir.

## Durum kodları nasıl seçilir
HTTP durum kodunun ilk hanesi sınıfını gösterir: 2xx başarı, 3xx yönlendirme, 4xx istemci hatası, 5xx sunucu hatası. Bir REST API'de sık kullanılanlar:

- **200 OK:** İşlem başarılı, gövdede sonuç var.
- **201 Created:** Yeni kaynak oluştu. `Location` başlığı yeni kaynağın adresini verir.
- **204 No Content:** İşlem başarılı, gövde yok. Silme için uygundur.
- **400 Bad Request:** İstek bozuk ya da doğrulamadan geçmedi.
- **401 Unauthorized:** Geçerli kimlik bilgisi yok.
- **403 Forbidden:** Kimlik belli, yetki yok.
- **404 Not Found:** Kaynak bulunamadı.
- **409 Conflict:** İstek kaynağın o anki durumuyla çelişiyor; oda dolu ya da ad alınmış.
- **429 Too Many Requests:** İstek sınırı aşıldı.
- **500 Internal Server Error:** Sunucuda beklenmeyen hata.
- **503 Service Unavailable:** Hizmet geçici olarak verilemiyor.

422 Unprocessable Content, biçimi doğru ama içeriği işlenemeyen istek içindir. Doğrulama hatasında 400 ya da 422 kullanan API'ler vardır; önemli olan API içinde tek seçime bağlı kalmaktır.

4xx ile 5xx ayrımı izleme için önemlidir. Kullanıcının hatalı girdisine 500 dönmek ekibi boşuna uyandırır, sunucu hatasına 400 dönmek gerçek arızayı gizler. Aynı isteği değiştirmeden yeniden denemek 503'te anlamlıdır, 400'de değildir.

## PUT, PATCH ve POST farkı
"POST oluşturur, PUT günceller" ezberi eksiktir. HTTP'de `PUT`, verilen adresteki kaynağın durumunu gönderilen temsille oluşturur ya da tamamen değiştirir. `POST`, gönderilen içeriği kaynağın kendi kurallarına göre işler; oluşturma bunun en yaygın kullanımıdır.

Belirleyici soru, adresi kimin seçtiğidir. `POST /rooms` isteğinde yeni odanın `id` değerini sunucu verir. `PUT /rooms/42/members/7` isteğinde istemci adresi bilir; üyelik yoksa oluşur ve 201, varsa değiştirilir ve 200 ya da 204 döner. İstek tekrarlanınca ikinci bir üyelik oluşmaz.

`PATCH` kısmi değişiklik içindir:

```http
PATCH /rooms/42
{ "name": "Fizik Odası" }
```

Burada kapasite aynı kalır. `PUT` ise kaynağın tamamını bekler; aynı gövde `PUT` ile gönderilseydi eksik alanlar boşaltılır ya da istek geçersiz sayılırdı.

`PATCH` uygularken "alan gönderilmedi" ile "alan `null` gönderildi" ayrılmalıdır. JSON Merge Patch (RFC 7396) biçiminde `null` alanı siler, gönderilmeyen alan ise değişmez. İsteği doğrudan sıradan bir Java nesnesine çevirmek bu iki durumu aynı gösterir.

Bütün alanları gönderen bir form için `PUT`, tek alanı değiştiren bir düğme için `PATCH` uygundur. Oturum başlatmak gibi kaynağın değiştirilmesine benzemeyen işlemler `POST` ile yapılır.

## REST'te kaynak adlandırma
REST'te adres (URI) bir kaynağı, yani ismi gösterir; yapılacak işi HTTP metodu söyler. Bu yüzden `POST /createRoom` yerine `POST /rooms` yazılır.

Yaygın kurallar şunlardır:

- Koleksiyonlar çoğul yazılır: `/rooms`, tek kaynak `/rooms/42`.
- İç içe kaynak sahipliği gösterir: `/rooms/42/members`, `/rooms/42/videos`.
- Kelimeler küçük harfle ve tire ile ayrılır: `/study-sessions`.
- Süzme ve sıralama sorgu parametresidir: `/rooms?tag=fizik&sort=name`.

İç içelik iki düzeyi geçmemelidir. `/users/3/rooms/42/videos/9/votes` yerine kendi kimliği olan kaynak kısa adres alır: `/videos/9/votes`.

Her işlem bir kaynağa kolayca dönüşmez. "Sıradaki videoya geç" gibi bir komut için `POST /rooms/42/queue/skip` yazmak kabul edilebilir. Durum değişikliği `PATCH /study-sessions/5` ile `{"status": "FINISHED"}` göndererek de anlatılabilir. Tutarlı olmak, kurala harfiyen uymaktan daha değerlidir.

Adrese gizli bilgi yazılmaz. Parola ya da token sorgu parametresinde olursa tarayıcı geçmişine ve sunucu kayıtlarına girer. Adresin iç yapıyı, örneğin tablo adını (`/tbl_room`) yansıtması da istenmez; veritabanı değişince API değişmek zorunda kalır.

## Sayfalama: offset ve imleç
Sayfalama (pagination), büyük bir listenin parça parça döndürülmesidir. Sayfalamasız bir uç, veri büyüdükçe yavaşlar, belleği doldurur ve istemciyi zorlar.

**Offset tabanlı** sayfalama sayfa numarasıyla çalışır: `/rooms?page=3&size=20`. SQL karşılığı `LIMIT 20 OFFSET 60` olur (sayfalar 0'dan sayılırsa). İstenen sayfaya atlanabilir ve toplam sayfa gösterilebilir. İki zayıf yönü vardır: veritabanı atlanan satırları da okur, bu nedenle ileri sayfalar yavaşlar; sayfalar arasında kayıt eklenir ya da silinirse kullanıcı bir satırı iki kez görür ya da hiç görmez.

**İmleç tabanlı** (cursor, keyset) sayfalama son görülen kaydın değerinden devam eder:

```sql
SELECT id, body FROM message
WHERE room_id = 42 AND id < 9150
ORDER BY id DESC
LIMIT 20;
```

Uygun indeksle ileri sayfalar da hızlıdır ve yeni kayıt sırayı kaydırmaz. Buna karşılık istenen sayfaya atlanamaz. Sohbet geçmişi ve sonsuz kaydırma için uygundur, yönetim tablosunda offset daha kullanışlıdır.

İki yöntemde de sıralama belirli olmalıdır. Yalnız `created_at` ile sıralamak, aynı ana ait kayıtlarda sırayı belirsiz bırakır; sona `id` eklenir. `size` için sunucuda üst sınır konur, yoksa istemci `size=1000000` gönderebilir. Toplam kayıt sayısı ek bir `COUNT` sorgusu ister; gerekmiyorsa hesaplanmaz.

## API sürümleme ne zaman gerekir
API sürümleme, var olan istemcileri bozacak bir değişikliği eski sürümü yaşatarak yayımlamaktır. Her değişiklik yeni sürüm gerektirmez. Yanıta yeni alan ya da isteğe bağlı bir parametre eklemek, istemciler tanımadıkları alanı yok sayıyorsa geriye uyumludur. Alan silmek, adını ya da tipini değiştirmek, zorunlu parametre eklemek kırıcı değişikliktir (breaking change).

Yaygın yöntemler:

- **Adreste:** `/api/v1/rooms`. Görünürdür ve denemesi kolaydır, ama aynı kaynağın iki adresi olur.
- **Başlıkta:** `X-API-Version: 2` gibi bir başlık. Adres temiz kalır, tarayıcıdan denemek zorlaşır.
- **İçerik türünde:** `Accept: application/vnd.ornek.v2+json`. HTTP'nin içerik pazarlığına uyar, kurulumu daha karmaşıktır.
- **Sorgu parametresinde:** `?version=2`. Basittir, unutulması kolaydır.

Spring Framework 7 sürümlemeyi doğrudan destekler: sürümün nereden okunacağı ayarlanır ve metot `@GetMapping(path = "/rooms", version = "2")` gibi eşlenir. Daha önceki sürümlerde bu eşleme elle kurulurdu.

Sürüm eklemenin bedeli vardır: iki sürüm de test edilir ve hatalar iki yerde düzeltilir. Bu yüzden önce uyumlu bir değişiklik aranır. Eski sürüm kapatılacaksa tarih önceden duyurulur ve kullanımın bittiği kayıtlardan izlenir. İstemcisi yalnız kendi arayüzü olan ve onunla birlikte yayımlanan bir projede sürümleme gerekmeyebilir.

## Durumsuzluk ne anlama gelir
Durumsuzluk (statelessness), sunucunun isteği anlamak için önceki istekleri hatırlamak zorunda olmamasıdır. İstek, kimlik bilgisi dahil gereken her şeyi taşır. REST'in temel kısıtlarından biridir.

Yanlış anlaşılan nokta, uygulamanın hiç veri saklamadığı düşüncesidir. Odalar ve üyeler elbette veritabanında durur; buna kaynak durumu denir. Sunucuda tutulmayan şey, "bu istemci az önce ikinci sayfadaydı" gibi istemciye özel konuşma durumudur. İstemci bunu `?page=3` ile kendisi bildirir.

Yararı yatay ölçeklemede görülür. Sunucu belleğinde oturum yoksa istek herhangi bir kopyaya gidebilir, bir kopya kapanınca kullanıcı etkilenmez. Oturum bellekte tutuluyorsa ya istemci hep aynı sunucuya yönlendirilir (sticky session) ya da oturumlar Redis gibi ortak bir depoya taşınır.

Bedelleri de vardır. Kimlik bilgisi her istekte gönderilir ve doğrulanır. İmzalı token kullanılıyorsa süresi dolmadan iptal etmek zorlaşır, çünkü sunucu token'ı kaydetmemiştir.

WebSocket bağlantısı durumludur: bağlantı belli bir sunucuya bağlıdır ve sunucu kimin bağlı olduğunu bilir. Birden çok sunucu varsa bir sunucudaki mesajın diğerindeki kullanıcılara ulaşması için ortak bir mesaj aracısı (broker) gerekir.

## Aynı POST isteği iki kez gelirse
İstemci `POST /rooms` gönderir, sunucu odayı oluşturur, ama yanıt yolda kaybolur. İstemci ne olduğunu bilemez ve yeniden dener. Kullanıcının düğmeye iki kez basması da aynı sonucu verir: iki oda oluşur.

Çözümler birbirini tamamlar:

- **Benzersizlik kısıtı.** İş kuralı izin veriyorsa en sağlam yoldur. `(room_id, user_id)` üzerinde `UNIQUE` kısıtı varsa ikinci üyelik eklenemez, sunucu 409 ya da var olan kaydı döndürür.
- **Idempotency anahtarı.** İstemci her işlem için rastgele bir değer üretip `Idempotency-Key` başlığında gönderir. Sunucu anahtarı sonuçla birlikte saklar; aynı anahtar gelirse işi yapmadan ilk sonucu döndürür. Ödeme gibi işlemlerde yaygındır.
- **PUT kullanmak.** Kaynağın kimliğini istemci belirleyebiliyorsa `PUT /rooms/{uuid}` tekrarlandığında ikinci kayıt oluşturmaz.

Arayüzde düğmeyi pasif yapmak yararlıdır, ama yeterli değildir; ağ hatasını ve başka istemcileri kapsamaz.

"Önce var mı diye bak, yoksa ekle" denetimi tek başına güvenli değildir. İki istek aynı anda bakıp ikisi de "yok" sonucunu alabilir. Anahtar ya da kısıt veritabanında benzersiz olmalı, çakışma hatası yakalanmalıdır. Idempotency anahtarları sonsuza kadar saklanmaz; örneğin 24 saat sonra silinir.

## Entity yerine neden DTO döndürülür
DTO (Data Transfer Object), API'nin aldığı ya da verdiği veriyi taşıyan nesnedir. JPA entity'sini doğrudan JSON'a çevirmek ilk bakışta kısa görünür, ama birkaç sorun getirir.

Birincisi veri sızmasıdır. `User` entity'sinde parola hash'i ya da e-posta varsa, `@JsonIgnore` gibi bir önlem alınmadıkça yanıta da girer. Entity'ye sonradan eklenen alanlar da aynı biçimde dışarı açılır. İkincisi bağımlılıktır: tablo değişince API sözleşmesi değişir. Üçüncüsü teknik sorunlardır; tembel yüklenen ilişkiler JSON üretilirken, kalıcılık bağlamı açıksa ek sorgular çalıştırır, kapalıysa `LazyInitializationException` verir; iki yönlü ilişkiler sonsuz döngüye girebilir.

```java
record OdaYaniti(Long id, String ad, int uyeSayisi) {
    static OdaYaniti from(Oda oda) {
        return new OdaYaniti(oda.getId(), oda.getAd(), oda.getUyeSayisi());
    }
}
```

İstek tarafında da DTO gerekir. İstek gövdesi doğrudan entity'ye bağlanırsa kullanıcı `"role": "ADMIN"` alanını ekleyerek kendi yetkisini değiştirebilir; buna toplu atama (mass assignment) açığı denir. İstek DTO'sunda yalnız değiştirilebilir alanlar bulunur.

Bedeli fazladan sınıf ve dönüştürme kodudur. `record` türü bunu epey azaltır. Dönüşüm küçük projede elle yazılabilir, alan sayısı artarsa MapStruct gibi bir araç kullanılabilir.

## HTTP önbelleği ve ETag
HTTP önbelleği, değişmemiş veriyi yeniden göndermemeyi sağlar. Sunucu ne kadar süreyle saklanabileceğini `Cache-Control` başlığıyla bildirir: `max-age=60` bir dakika taze sayılacağını, `no-store` hiç saklanmayacağını söyler. `no-cache` adı yanıltıcıdır; saklanabilir, ama her kullanımdan önce sunucuya sorulmalıdır.

`ETag`, yanıtın sürümünü gösteren bir değerdir. İki işe yarar.

**Koşullu okuma:** İstemci elindeki değeri `If-None-Match` ile gönderir. Kaynak değişmemişse sunucu gövdesiz 304 Not Modified döner.

**Kayıp güncellemeyi önleme:** İstemci güncellerken `If-Match` gönderir. Kaynak arada başkası tarafından değiştirilmişse sunucu 412 Precondition Failed döner ve değişikliği ezmez. Bu karşılaştırmayı uygulama yazar; kod başlığa bakmazsa `If-Match` koruma sağlamaz.

```text
GET /rooms/42            -> 200, ETag: "v7"
PUT /rooms/42
If-Match: "v7"           -> kaynak artık "v8" ise 412
```

Yanıt yalnız entity'nin kendi alanlarından oluşuyorsa `ETag` sürüm numarasından (`@Version`) üretilebilir. Yanıtta üye listesi gibi ilişkili veri de varsa bu yetmez; ilişki değişince sürüm artmayabilir ve istemci yanlışlıkla 304 alır.

Kullanıcıya özel yanıtlarda `Cache-Control: private` ya da `no-store` kullanılır; aksi durumda ortadaki paylaşılan bir önbellek bir kullanıcının verisini diğerine gösterebilir. 304 yanıtı ağ trafiğini azaltır, ama sunucu `ETag`'i hesaplamak için yanıtı baştan üretiyorsa veritabanı yükü azalmaz.
