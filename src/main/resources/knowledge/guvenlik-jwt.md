---
id: guvenlik-jwt
title: Web Güvenliği ve JWT
category: TECHNICAL
license: CC BY 4.0
origin: Yapay zekâ desteğiyle yazıldı, ekipten bir kişi (Ayberk) onayladı
---

# Web Güvenliği ve JWT

## Kimlik doğrulama ve yetkilendirme farkı
Kimlik doğrulama (authentication) "sen kimsin" sorusunu, yetkilendirme (authorization) "bunu yapmaya iznin var mı" sorusunu cevaplar. Önce kimlik belirlenir, sonra yetkiye bakılır. Kullanıcı adı ve parola ile giriş yapmak kimlik doğrulamadır. Giriş yapmış kullanıcının yalnız sahibi olduğu odayı silebilmesi yetkilendirmedir.

Yetkilendirme iki düzeyde yapılır. Rol düzeyinde "yönetici ucu yalnız ADMIN rolüne açık" denir. Kayıt düzeyinde ise "bu oda bu kullanıcının mı" sorulur. İkincisi veriye bağlı olduğu için yalnız adrese ve role bakan kurallarla çözülemez; genellikle servis katmanında ya da `@PreAuthorize` ile çağrılan bir denetimle yapılır.

Spring Security bir filtre zinciri (filter chain) olarak çalışır. İstek controller'a gelmeden filtrelerden geçer: kimlik bilgisi okunur, doğrulanır ve `SecurityContext` içine konur; ardından adres kuralları uygulanır. Metot düzeyinde `@PreAuthorize`, `@EnableMethodSecurity` açıldıysa çalışır.

```java
http.authorizeHttpRequests(kural -> kural
    .requestMatchers("/api/auth/**").permitAll()
    .anyRequest().authenticated());
```

Son satır, kalan her adresin kimlik doğrulaması istediğini açıkça söyler. Unutulursa `authorizeHttpRequests` hiçbir kurala uymayan isteği reddeder; yeni uç açık kalmaz, giriş yapmış kullanıcı bile 403 alır. Asıl tehlike sona `anyRequest().permitAll()` yazmaktır: yeni eklenen her uç fark edilmeden herkese açılır. Düğmeyi arayüzde gizlemek yetkilendirme değildir; istek tarayıcı dışından da gönderilebilir.

## Parola nasıl saklanır
Parola düz metin olarak da şifrelenerek de saklanmaz. Şifreleme (encryption) geri döndürülebilir; anahtar çalınırsa bütün parolalar açılır. Parola için tek yönlü ve yavaş bir özet (hash) işlevi kullanılır: Argon2id, scrypt, bcrypt ya da PBKDF2.

SHA-256 parola için uygun değildir, çünkü hızlıdır. Saldırgan ele geçirdiği özetler üzerinde ekran kartıyla saniyede çok büyük sayıda deneme yapabilir. bcrypt'teki iş çarpanı (work factor) hesabı bilerek yavaşlatır; değer bir artınca süre yaklaşık iki katına çıkar.

Tuz (salt), her parola için rastgele üretilen ve özetle birlikte saklanan değerdir. Gizli değildir. Aynı parolayı seçen iki kullanıcının özetini farklılaştırır ve hazır tabloları (rainbow table) işe yaramaz kılar. bcrypt tuzu kendisi üretir ve sonucun içine yazar. Biber (pepper) ise bütün parolalar için ortak, veritabanı dışında tutulan gizli bir değerdir.

OWASP yeni sistemlerde Argon2id önerir; bcrypt kullanılacaksa iş çarpanının en az 10 olmasını ister. bcrypt en çok 72 baytlık girdiyi işler, bu yüzden uzunluk sınırı konur.

```java
String ozet = encoder.encode(parola);
boolean dogru = encoder.matches(girilen, ozet);
```

Özeti yeniden üretip `equals` ile karşılaştırmak çalışmaz; tuz her seferinde farklıdır, karşılaştırmayı `matches` yapar.

## JWT'nin yapısı
JWT (JSON Web Token), taraflar arasında bilgi taşıyan kısa bir metindir. API'lerde en yaygın biçimi imzalı olandır (JWS) ve noktayla ayrılmış üç bölümden oluşur: `başlık.içerik.imza`.

- **Başlık (header):** İmza algoritmasını belirtir, örneğin `{"alg": "HS256"}`.
- **İçerik (payload):** Bilgileri (claim) taşır. Standart alanlardan bazıları: `sub` (kullanıcı), `iss` (üreten), `aud` (hedef), `iat` (üretim zamanı), `exp` (bitiş zamanı).
- **İmza (signature):** İlk iki bölümün anahtarla imzalanmış hâlidir.

İlk iki bölüm base64url ile kodlanır. Kodlama şifreleme değildir: token'ı eline geçiren herkes içeriği okuyabilir. İmza yalnız içeriğin değiştirilmediğini ve anahtar sahibince üretildiğini kanıtlar. Bu yüzden JWT içine parola ya da gizli kişisel bilgi konmaz. İçeriğin gizli kalması gerekiyorsa şifreli biçim (JWE) vardır.

HS256 imzalama ve doğrulama için aynı gizli anahtarı kullanır, anahtar en az 256 bit olmalıdır. RS256 özel anahtarla imzalar, açık anahtarla doğrular; doğrulayan başka servisler varsa uygundur, çünkü onlara imzalama yetkisi verilmez.

Sunucu her istekte imzayı ve `exp` değerini denetler, varsa `iss` ve `aud` değerlerine de bakar. Kabul edilen algoritma sunucuda sabitlenir; token'ın başlığındaki `alg` değerine güvenmek, `none` yazan sahte bir token'ın kabul edilmesine yol açabilir.

## JWT'nin sınırları ve iptal sorunu
İmzalı bir JWT'nin en önemli sınırı, süresi dolmadan iptal edilmesinin zor olmasıdır. Sunucu yalnız imzaya ve bitiş zamanına bakıyorsa çıkış yapan, parolasını değiştiren ya da yetkisi alınan kullanıcının token'ı `exp` anına kadar geçerli kalır. "Çıkış yapınca istemci token'ı siler" cevabı eksiktir; kopyalanmış token çalışmayı sürdürür.

Yaygın çözümler:

- **Kısa ömürlü erişim token'ı ve yenileme token'ı (refresh token):** Erişim token'ı örneğin 15 dakika yaşar. Yenileme token'ı daha uzun ömürlüdür, sunucuda kayıtlıdır ve iptal edilebilir.
- **Engelleme listesi:** İptal edilen token'ın kimliği (`jti`) bitiş zamanına kadar saklanır.
- **Sürüm numarası:** Kullanıcı kaydındaki sayı token'a yazılır; parola değişince sayı artar ve eski token'lar reddedilir.

Son iki yöntem her istekte ortak bir depoya bakmayı gerektirir. Böylece JWT'nin "sunucuda durum yok" kazancının bir kısmı geri verilir; bu bilinçli bir seçimdir.

Token'daki rol bilgisi de eskiyebilir. Kritik işlemlerde güncel yetki veritabanından okunur.

Klasik sunucu oturumu (session) hâlâ geçerli bir seçenektir. Tek sunuculu ve yalnız tarayıcıdan kullanılan bir uygulamada iptali kolaydır ve daha basittir. JWT, birden çok servisin aynı kimliği doğrulaması gerektiğinde ya da mobil istemcilerde daha çok yarar sağlar.

## 401 ve 403 farkı
401 Unauthorized, istekte geçerli kimlik bilgisi olmadığını söyler: token hiç gönderilmemiştir, süresi dolmuştur ya da imzası bozuktur. 403 Forbidden, sunucunun isteği anladığını ama yerine getirmeyi reddettiğini söyler: kullanıcı bellidir, izni yoktur.

401'in adı yanıltıcıdır; "Unauthorized" yazar ama kimlik doğrulama eksikliğini anlatır. HTTP standardı 401 yanıtında `WWW-Authenticate` başlığını zorunlu kılar; bu başlık istemciye hangi yöntemi kullanacağını bildirir.

İstemcinin davranışı koda göre değişir. 401 alınca giriş ekranına yönlendirir ya da token'ı yeniler. 403'te yeniden giriş yapmak işe yaramaz, kullanıcıya yetkisi olmadığı söylenir. İki kodu karıştıran bir API, istemciyi sonsuz giriş döngüsüne sokabilir.

Bir üçüncü seçenek 404'tür. Özel bir odaya üye olmayan kullanıcıya 403 dönmek o odanın var olduğunu açığa vurur. Varlığı gizlemek gerekiyorsa standart, 403 yerine 404 dönmeye izin verir. Bu seçim yapılırsa aynı tür kaynağın bütün uçlarında uygulanır; biri 403, diğeri 404 dönerse bilgi yine sızar.

Spring Security'de kimliği belirsiz isteğin yanıtını `AuthenticationEntryPoint`, yetkisi yetmeyen kullanıcının yanıtını `AccessDeniedHandler` üretir. HTTP Basic ya da kaynak sunucusu (resource server) desteği 401 dönen bir giriş noktası kurar. Yalnız kendi yazılan bir JWT filtresi varsa ve giriş noktası ayarlanmadıysa varsayılan yanıt 403'tür. 401 için bir giriş noktası tanımlanır; hazır `HttpStatusEntryPoint` yalnız kodu yazar, `WWW-Authenticate` başlığını eklemez. Yanlış parola denemesinde de 401 dönülür.

## CORS ne yapar, ne yapmaz
Tarayıcılar aynı köken kuralını (same-origin policy) uygular: `https://app.example.com` adresinden yüklenen JavaScript, `https://api.example.com` yanıtını varsayılan olarak okuyamaz. Köken (origin) şema, alan adı ve porttan oluşur; `localhost:5173` ile `localhost:8080` farklı kökenlerdir. CORS (Cross-Origin Resource Sharing), sunucunun hangi kökenlere izin verdiğini yanıt başlıklarıyla bildirmesidir.

Bazı istekler doğrudan gönderilir. `PUT`, `DELETE`, `Content-Type: application/json` ya da `Authorization` başlığı içeren istekten önce ise tarayıcı `OPTIONS` ile ön kontrol (preflight) yapar. Sunucu izin verirse asıl istek gider.

En yaygın yanılgı, CORS'un API'yi koruduğunu düşünmektir. Kuralı uygulayan tarayıcıdır; `curl`, Postman ya da başka bir sunucu bu denetime takılmaz. CORS aynı köken kuralını sıkılaştırmaz, gevşetir. Yetki denetiminin yerini tutmaz.

"CORS hatası" istemci kodunu değiştirerek giderilmez, izin sunucuda verilir:

```java
CorsConfiguration ayar = new CorsConfiguration();
ayar.setAllowedOrigins(List.of("https://app.example.com"));
ayar.setAllowedMethods(List.of("GET", "POST", "PATCH", "DELETE"));
ayar.setAllowedHeaders(List.of("Authorization", "Content-Type"));
```

Çerezli isteklerde `Access-Control-Allow-Origin: *` kabul edilmez, köken açıkça yazılmalıdır. Gelen her `Origin` değerini denetlemeden geri yazmak bu korumayı boşa çıkarır. Spring Security kullanılıyorsa CORS orada da etkinleştirilir; yoksa ön kontrol isteği 401 ya da 403 ile reddedilebilir.

## CSRF saldırısı ve token tabanlı API
CSRF (Cross-Site Request Forgery), kullanıcının açık oturumunun başka bir site tarafından kötüye kullanılmasıdır. Kullanıcı `app.example.com` sitesinde oturum açmışken kötü niyetli bir sayfayı açar. Sayfadaki gizli form `POST app.example.com/transfer` gönderir ve tarayıcı oturum çerezini kendiliğinden ekler. Sunucu isteği gerçek sanır.

Sorunun kaynağı, kimlik bilgisinin tarayıcı tarafından otomatik gönderilmesidir. Korunma yolları:

- **CSRF token'ı:** Sunucunun ürettiği rastgele değer formda ya da özel bir başlıkta geri beklenir. Saldırgan sayfa bu değeri okuyamaz.
- **`SameSite` çerezi:** `Lax` ya da `Strict`, çerezin başka siteden gelen isteklere eklenmesini kısıtlar. Ek bir katman olarak kullanılır.

Token `Authorization: Bearer ...` başlığında gönderiliyorsa tarayıcı onu kendiliğinden eklemez, klasik CSRF bu API'de çalışmaz. Spring Security'de `csrf.disable()` ancak bu durumda gerekçelidir. JWT çerezde tutuluyorsa CSRF riski geri gelir ve koruma gerekir. "JWT kullanıyoruz, CSRF olmaz" cevabı bu yüzden yanlıştır; belirleyici olan token'ın nasıl taşındığıdır.

Saklama yerinin de bedeli vardır. `localStorage` içindeki token'ı sayfaya sızan bir JavaScript (XSS) okuyabilir. `HttpOnly` çerez JavaScript'e kapalıdır, ama CSRF koruması ister. XSS varsa saldırgan kullanıcının adına istek gönderebildiği için iki yöntem de tek başına yetmez.

## SQL injection nasıl önlenir
SQL injection, kullanıcıdan gelen metnin SQL komutunun parçası hâline gelmesidir:

```java
// Hatalı
String sql = "SELECT * FROM users WHERE username = '" + ad + "'";
```

`ad` değeri `' OR '1'='1` olursa koşul her satır için doğru olur ve bütün kullanıcılar döner. Aynı yolla başka tablolar okunabilir; sorgunun türüne ve sürücü ayarına göre veri de değiştirilebilir.

Asıl çözüm parametreli sorgudur (prepared statement):

```java
var sorgu = baglanti.prepareStatement(
    "SELECT * FROM users WHERE username = ?");
sorgu.setString(1, ad);
```

Komutun yapısı ile değer birbirinden ayrı tutulur; parametrenin içindeki tırnak SQL olarak yorumlanmaz. Bunu sürücü sağlar: değeri sunucuya ayrı gönderir ya da kurallara uygun biçimde kaçırarak yerleştirir. MySQL Connector/J varsayılan olarak ikincisini yapar. JPQL'de aynı iş `where u.ad = :ad` ve `setParameter` ile yapılır. JPA kullanmak tek başına koruma değildir: JPQL ya da native sorgu metin birleştirerek kurulursa açık yine oluşur.

Tablo adı, sütun adı ve sıralama yönü parametre olamaz. `?sort=name` değeri doğrudan `ORDER BY` içine eklenmez; izin verilen sütunların listesinden (allow-list) seçilir.

Tırnakları uygulama kodunda elle kaçırmak (escape) güvenilir değildir, bir yer kolayca unutulur. Girdi doğrulama yararlı bir ek katmandır, parametreli sorgunun yerini tutmaz. Uygulamanın veritabanı kullanıcısına yalnız gereken yetkiler verilirse olası bir açığın zararı da küçülür.

## Kaynak sahipliği denetimi (IDOR)
IDOR (Insecure Direct Object Reference), sunucunun isteği yapan kişinin o kayda erişme hakkını denetlememesidir. OWASP'ın 2023 API güvenliği listesinde Broken Object Level Authorization adıyla ilk sıradadır.

Ali kendi notunu `GET /notes/17` ile açar. Adresi `/notes/18` yapınca Ayşe'nin notu geliyorsa açık vardır. Ali'nin token'ı geçerlidir, rolü doğrudur; eksik olan sahiplik denetimidir. Bu yüzden `authenticated()` kuralı sorunu yakalamaz.

Denetim, kaydı okuyan sorguya eklenebilir:

```text
select n from CalismaNotu n
where n.id = :id and n.sahip.id = :kullaniciId
```

Kayıt başkasınınsa sonuç boş gelir ve 404 döner. Oda gibi üyelik gerektiren kaynaklarda `room_member` tablosunda üyelik aranır.

Yaygın hatalar:

- Kullanıcı kimliğini istek gövdesinden almak. `{"userId": 5}` değiştirilebilir; kimlik doğrulanmış token'dan okunur.
- Yalnız `GET` ucunu korumak, `PUT` ve `DELETE` uçlarını unutmak.
- İç içe adreste yalnız üst kaynağı denetlemek. `/rooms/42/videos/9` isteğinde 9 numaralı videonun gerçekten 42 numaralı odaya ait olduğu da sınanır.
- `id` yerine UUID kullanıp denetimi atlamak. UUID tahmini zorlaştırır, ama paylaşılan bir bağlantıyla sızabilir.

Bu denetim her uç için bir testle korunur: ikinci bir kullanıcı aynı isteği gönderir ve 403 ya da 404 beklenir.

## Giriş ucu nasıl korunur
Giriş ucu herkese açık olduğu için saldırıların ilk hedefidir. Kaba kuvvet (brute force) tek hesapta çok parola dener. Credential stuffing, başka sitelerden sızmış kullanıcı adı ve parola çiftlerini dener.

Başlıca önlemler:

- **Deneme sınırı:** Hesap ve IP adresine göre sayılır, aşılınca 429 dönülür. Yalnız IP'ye bakmak yetmez, saldırı birçok adresten gelebilir. Hesabı tamamen kilitlemek ise saldırgana başkasının hesabını kapatma fırsatı verir; artan bekleme süresi daha dengelidir.
- **Genel hata mesajı:** "Kullanıcı adı veya parola hatalı" yazılır. "Böyle bir kullanıcı yok" demek kayıtlı hesapların listesini çıkarmaya yarar (user enumeration).
- **Eşit süre:** Kullanıcı yoksa parola özeti hesaplanmadan dönülürse yanıt belirgin biçimde hızlı gelir ve aynı bilgi süreden sızar. Sahte bir özetle yine `matches` çağırmak farkı azaltır.
- **HTTPS:** Parola ve token yolda okunamaz.

Parola kuralında uzunluk, karmaşık karakter zorunluluğundan daha yararlıdır. Sızmış parolalar listesiyle karşılaştırmak zayıf seçimleri eler.

Hassas uygulamalarda çok faktörlü kimlik doğrulama (multi-factor authentication) eklenir; parola çalınsa bile telefon ya da güvenlik anahtarı gibi ikinci bir faktör gerekir. Başarısız denemeler zaman, hesap ve adresle kayda geçirilir, girilen parola kayda yazılmaz.
