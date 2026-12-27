---
id: jpa-transaction
title: JPA ve Transaction Yönetimi
category: TECHNICAL
license: CC BY 4.0
origin: Yapay zekâ desteğiyle yazıldı, ekipten bir kişi (Ayberk) onayladı
---

# JPA ve Transaction Yönetimi

## Transaction ve ACID özellikleri
Transaction, birlikte başarılı ya da birlikte başarısız olması gereken veritabanı işlemleri grubudur. Oda oluşturan bir istek hem `room` satırını hem kurucunun üyelik satırını ekler. İkinci ekleme başarısız olursa üyesiz bir oda kalmamalıdır; transaction ikisini birlikte geri alır (rollback).

ACID dört özelliğin baş harfleridir:

- **Atomicity (bölünmezlik):** Ya bütün işlemler kaydedilir ya hiçbiri.
- **Consistency (tutarlılık):** Transaction sonunda tanımlı kısıtlar sağlanır. Uygulamaya özel kuralları doğru yazmak yine geliştiricinin işidir.
- **Isolation (yalıtım):** Aynı anda çalışan transaction'ların birbirini ne ölçüde göreceğini belirler. Derecesi yalıtım seviyesiyle ayarlanır.
- **Durability (kalıcılık):** Onaylanan (commit) değişiklik, sunucu çökse de kaybolmaz.

Sık yapılan hata, transaction kullanınca eşzamanlılık sorunlarının tamamen bittiğini sanmaktır. İki transaction aynı satırı okuyup değiştirirse varsayılan yalıtım seviyesinde biri diğerinin değişikliğini ezebilir.

Transaction kısa tutulur. İçinde e-posta göndermek ya da dış bir API çağırmak bağlantıyı ve kilitleri gereksiz yere tutar. Üstelik gönderilen e-posta geri alınamaz; bu işler commit sonrasına, örneğin `@TransactionalEventListener` metoduna bırakılır. Bu metot varsayılan olarak aynı thread'de çalışır ve bağlantı o bitene kadar havuza dönmez; uzun süren işler ayrıca `@Async` (`@EnableAsync` ile) ya da bir kuyrukla ayrılır.

## Entity durumları ve dirty checking
JPA'da bir entity dört durumdan birindedir:

- **Transient (yeni):** `new Oda()` ile oluşturulmuş, veritabanından habersiz nesne.
- **Managed (yönetilen):** Kalıcılık bağlamına (persistence context) bağlı nesne. `persist` edilen ya da `find` ile okunan nesne bu durumdadır.
- **Detached (kopuk):** Kimliği vardır, ama bağlam kapandığı ya da nesne `detach`/`clear` ile bağlamdan çıkarıldığı için artık izlenmez.
- **Removed (silinecek):** `remove` çağrılmış, satırı silinmek üzere işaretlenmiş nesne.

Yönetilen nesnede yapılan değişiklik için ayrıca kaydetme çağrısı gerekmez:

```java
@Transactional
public void adDegistir(Long id, String ad) {
    Oda oda = em.find(Oda.class, id);
    oda.setAd(ad); // commit öncesinde UPDATE üretilir
}
```

Hibernate nesnenin ilk hâlini saklar ve flush sırasında karşılaştırır; buna dirty checking denir. Flush, bekleyen değişikliklerin SQL olarak veritabanına gönderilmesidir. Varsayılan ayarda commit'ten önce ve sonucu etkilenebilecek bir sorgudan önce yapılır. Flush commit değildir, sonrasında rollback hâlâ mümkündür.

`merge` sık yanlış anlaşılır. Verilen kopuk nesneyi yönetilen yapmaz; değerlerini yönetilen bir kopyaya aktarır ve o kopyayı döndürür. Sonraki değişiklikler dönen nesnede yapılmalıdır. Aynı bağlam içinde aynı `id` iki kez `find` ile istenirse tek nesne döner, ikinci sorgu çalışmaz (birinci seviye önbellek).

## Lazy loading ve LazyInitializationException
Tembel yükleme (lazy loading), ilişkili verinin ancak kullanıldığında sorgulanmasıdır. Hibernate ilişkinin yerine bir vekil nesne ya da özel bir koleksiyon koyar; ilk erişimde sorgu çalışır. Hevesli yükleme (eager loading) ise ilişkiyi entity ile birlikte getirir.

Jakarta Persistence varsayılanları şöyledir: `@OneToMany` ve `@ManyToMany` LAZY, `@ManyToOne` ve `@OneToOne` EAGER. Yaygın öneri, `@ManyToOne` için de `fetch = FetchType.LAZY` yazmak ve gereken ilişkiyi sorguda açıkça istemektir. EAGER bir ilişki, ihtiyaç duyulmayan her sorguda da yüklenir.

Kalıcılık bağlamı kapandıktan sonra yüklenmemiş bir ilişkiye erişilirse Hibernate `LazyInitializationException` verir. Tipik senaryo, servisin entity döndürmesi ve ilişkinin transaction bittikten sonra okunmasıdır.

Doğru çözüm, gereken veriyi transaction içinde yüklemek ve DTO'ya çevirip döndürmektir. İlişkiyi EAGER yapmak hatayı gizler, sorgu sayısını artırır.

Spring Boot web uygulamalarında `spring.jpa.open-in-view` varsayılan olarak açıktır: bağlam yanıt üretilene kadar açık kalır ve istek içinde bu hata görülmez. Bedeli, JSON üretilirken fark edilmeyen sorguların çalışması ve veritabanı bağlantısının daha uzun tutulabilmesidir. Ayarı `false` yapmak eksik yüklemeleri geliştirme sırasında ortaya çıkarır.

## N+1 sorgu sorunu
N+1 sorunu, bir liste için bir sorgu, listedeki her kayıt için de bir ek sorgu çalışmasıdır. 20 odayı getirip her birinin sahibini okumak 1 + 20 = 21 sorgu üretebilir:

```java
List<Oda> odalar = em.createQuery("select o from Oda o", Oda.class)
    .getResultList();
for (Oda oda : odalar) {
    oda.getSahip().getAd(); // yüklenmemiş her sahip için ek sorgu
}
```

Sorun geliştirme sırasında az veriyle fark edilmez, canlıda sayfa yavaşlar. Hibernate'in SQL kaydını açmak ya da testte sorgu sayısını denetlemek onu görünür kılar.

EAGER yapmak çözüm değildir. JPQL sorgusu ilişkiyi kendiliğinden JOIN ile almaz; Hibernate EAGER ilişki için yine ek sorgular çalıştırır.

Çözümler:

- **Fetch join:** `select o from Oda o join fetch o.sahip` tek sorguda getirir.
- **Entity graph:** Aynı isteği sorgu metnini değiştirmeden bildirir.
- **Toplu yükleme:** `@BatchSize` ya da `hibernate.default_batch_fetch_size`, ilişkileri `IN (...)` ile gruplar hâlinde getirir.
- **DTO sorgusu:** Yalnız gereken sütunlar seçilir; liste ekranları için en hafif yoldur.

Fetch join ile sayfalama sürüme bağlıdır. `@OneToMany` bir koleksiyon fetch join ile alınırsa satırlar çoğalır. Hibernate 7.4'ten önce `LIMIT` bu yüzden SQL'e yazılmaz, bütün satırlar belleğe alınıp sayfalama orada yapılırdı; çözüm önce sayfadaki `id`'leri, sonra ilişkileri ikinci sorguyla çekmekti. Hibernate 7.4 (Spring Boot 4.1) sınırı bir alt sorguyla veritabanında uygular. Sıralama koleksiyonun bir sütununa göreyse sayfalama yine bellekte yapılır ve Hibernate uyarı yazar.

## @Transactional nasıl çalışır ve ne zaman geri alır
Spring'de `@Transactional` bir proxy ile çalışır. Metoda dışarıdan gelen çağrıda proxy transaction başlatır, metodu çalıştırır, sonuca göre commit ya da rollback yapar.

Varsayılan kural her hatada geri almak değildir. `RuntimeException` ve `Error` rollback yapar; checked exception fırlatılırsa transaction commit edilir. Checked hatada da geri almak için `@Transactional(rollbackFor = Exception.class)` yazılır.

Çalışmadığı ya da beklenmedik davrandığı durumlar:

- Aynı sınıftaki başka bir metottan `this` üzerinden çağrılırsa proxy atlanır ve ek açıklama etkisiz kalır.
- `private` metotlarda uygulanmaz.
- Exception metot içinde yakalanıp yutulursa Spring hatayı görmez ve commit eder. Yakalanan unchecked hata, aynı transaction'a katılan başka bir bean'in `@Transactional` metodundan geldiyse durum farklıdır: transaction geri alınmak üzere işaretlenmiştir ve commit sırasında `UnexpectedRollbackException` oluşur.

```java
@Transactional
public void katil(long odaId, long uyeId) throws IOException {
    uyelikDeposu.ekle(odaId, uyeId);
    dosyaYaz(uyeId); // IOException çıkarsa üyelik yine kaydedilir
}
```

`@Transactional(readOnly = true)` okuma işlemleri için bir ipucudur. Hibernate bu durumda kendiliğinden flush yapmaz ve dirty checking maliyetinden kaçınılır. Yazmayı kesin olarak engelleyen bir güvenlik önlemi sayılmaz.

Ek açıklama genellikle servis katmanına konur, çünkü bir iş kuralı birden çok depo çağrısını kapsar. Controller'a koymak transaction'ı gereksiz uzatır.

## Transaction yayılımı (propagation)
Yayılım (propagation), `@Transactional` bir metodun, zaten açık bir transaction varken nasıl davranacağını belirler.

- `REQUIRED` varsayılandır: açık transaction varsa ona katılır, yoksa yenisini başlatır.
- `REQUIRES_NEW` her zaman bağımsız bir transaction açar; dıştaki askıya alınır.
- `MANDATORY` açık transaction yoksa hata verir.
- `SUPPORTS` varsa katılır, yoksa transaction olmadan çalışır.

`REQUIRED` ile ilgili bilinen tuzak şudur: İçteki servisin `@Transactional` metodu `RuntimeException` fırlatır, dıştaki servis onu yakalayıp devam eder. İki metot aynı transaction'ı paylaştığı için içteki hata transaction'ı "yalnız geri alınabilir" (rollback-only) olarak işaretlemiştir. Dış metot normal bitse bile commit yapılamaz ve `UnexpectedRollbackException` oluşur.

`REQUIRES_NEW`, ana iş geri alınsa da kalması gereken kayıtlar için uygundur; başarısız giriş denemesini kaydetmek örnektir. Bedeli ikinci bir veritabanı bağlantısıdır: dış transaction bağlantısını tutarken içteki yenisini ister. Havuz küçükse ve çok sayıda istek aynı anda bunu yaparsa hepsi birbirini bekler.

`REQUIRES_NEW` yazılan metot da başka bir bean üzerinden çağrılmalıdır. Aynı sınıfın içinden çağrılırsa proxy devreye girmez ve metot dıştaki transaction içinde çalışır. İki transaction aynı satırı değiştirmeye kalkarsa içteki, dıştakinin kilidini bekleyip zaman aşımına uğrar.

## Yalıtım seviyeleri
Yalıtım seviyesi (isolation level), aynı anda çalışan transaction'ların birbirinin değişikliklerini ne ölçüde göreceğini belirler. SQL standardı üç okuma sorununa göre dört seviye tanımlar:

| Seviye | Dirty read | Non-repeatable read | Phantom read |
|---|---|---|---|
| READ UNCOMMITTED | Olabilir | Olabilir | Olabilir |
| READ COMMITTED | Olmaz | Olabilir | Olabilir |
| REPEATABLE READ | Olmaz | Olmaz | Olabilir |
| SERIALIZABLE | Olmaz | Olmaz | Olmaz |

Dirty read, onaylanmamış veriyi okumaktır. Non-repeatable read, aynı satırın ikinci okumada değişmiş olmasıdır. Phantom read, aynı koşullu sorgunun ikinci seferde yeni satırlar getirmesidir. Tablo standardın izin verdiği en kötü durumu gösterir, veritabanları daha sıkı davranabilir.

MySQL 8.4'te InnoDB'nin varsayılanı REPEATABLE READ, PostgreSQL'in varsayılanı READ COMMITTED'dır. InnoDB, REPEATABLE READ seviyesinde ilk okumada bir anlık görüntü (snapshot) alır; aynı transaction'daki kilitsiz `SELECT`'ler bunu kullanır.

Bundan bir tuzak doğar. Önce düz bir `SELECT` yapıp sonra satırı `FOR UPDATE` ile kilitleyen kod, ardından düz `SELECT COUNT(*)` çalıştırırsa eski görüntüdeki sayıyı görür. Kilitli okumalar ise en güncel onaylanmış veriyi okur. Bu nedenle "kilitle, say, ekle" akışında kilit ilk sorgu olmalıdır.

Seviyeyi yükseltmek bedelsiz değildir: SERIALIZABLE daha çok bekleme ve deadlock getirir. Çoğu uygulama varsayılanda kalır, kritik yerleri kilit ya da kısıtla korur.

## Kayıp güncelleme (lost update)
Kayıp güncelleme (lost update), iki transaction'ın aynı veriyi okuyup değiştirmesi ve sonra yazanın öncekini ezmesidir. Beş kişilik bir odada dört üye olsun:

1. A transaction'ı üye sayısını 4 okur.
2. B transaction'ı da 4 okur.
3. A sayıyı 5 yapar ve onaylar.
4. B de 5 yazar ve onaylar.

İki kişi eklenmiştir, sayaç ise 5 gösterir; oda sınırı aşılmıştır. Kod tek kullanıcıyla test edildiğinde hata görünmez. `@Transactional` bunu tek başına önlemez; MySQL'in varsayılan REPEATABLE READ seviyesi de önlemez, çünkü iki okuma da kilitsizdir.

Çözüm seçenekleri:

- **Tek komutta koşullu güncelleme:** `UPDATE room SET member_count = member_count + 1 WHERE id = ? AND member_count < 5`. Etkilenen satır sayısı 0 ise oda doludur. Kısa ve hızlıdır.
- **İyimser kilit:** `@Version` alanı eklenir, ikinci yazan hata alır.
- **Kötümser kilit:** Oda satırı okunurken kilitlenir, ikinci transaction bekler.
- **Benzersizlik kısıtı:** Aynı kişinin iki kez eklenmesini önler, ama toplam sayıyı sınırlamaz.

Hibernate varsayılan olarak değişen satırın bütün sütunlarını yazar. İki istek farklı alanları değiştirse bile sonra yazan, diğer alanı eski değerine döndürebilir. `@DynamicUpdate` yalnız değişen sütunları yazar; `@Version` ise çakışmayı doğrudan yakalar.

## İyimser ve kötümser kilitleme
İyimser kilitleme (optimistic locking) çakışmanın nadir olduğunu varsayar ve satırı kilitlemez. Entity'ye bir sürüm alanı eklenir:

```java
@Version
private long surum;
```

Hibernate güncellemeyi `UPDATE ... SET surum = 8 WHERE id = 42 AND surum = 7` biçiminde yapar. Başka biri satırı değiştirdiyse hiçbir satır güncellenmez ve `OptimisticLockException` oluşur; Spring bunu `ObjectOptimisticLockingFailureException` olarak iletir. Uygulama ya işlemi yeniden dener ya da kullanıcıya 409 ile "kayıt değişmiş" der.

Kötümser kilitleme (pessimistic locking) satırı okurken kilitler. JPA'da `LockModeType.PESSIMISTIC_WRITE`, MySQL'de `SELECT ... FOR UPDATE` sorgusuna karşılık gelir. Aynı satırı kilitlemek isteyen diğer transaction, ilki bitene kadar bekler.

Seçim çakışma sıklığına bağlıdır. Oda açıklamasını düzenlemek gibi seyrek çakışan işlerde iyimser kilit uygundur; bekleme yoktur. Son boş yeri kapma gibi yoğun çakışmada iyimser kilit sürekli hata ve yeniden deneme üretir, kötümser kilit daha öngörülebilirdir.

Kötümser kilidin riskleri bekleme, kilit zaman aşımı ve deadlock'tır; bu yüzden transaction kısa tutulur. Kilit yalnız transaction içinde geçerlidir. Formu açıp beş dakika sonra kaydeden kullanıcı için kötümser kilit kullanılmaz. `@Version` değeri formla birlikte taşınır ve kaydederken veritabanındaki sürümle karşılaştırılır. Formdaki değeri yeniden okunan yönetilen nesneye yazmak yetmez, Hibernate kendi okuduğu sürümü kullanır; karşılaştırma elle yapılır ya da eski sürümü taşıyan kopuk nesne `merge` edilir.

## Deadlock neden olur, nasıl ele alınır
Deadlock (kilitlenme), iki ya da daha çok transaction'ın birbirinin tuttuğu kilitleri döngü hâlinde beklemesidir:

```text
T1: UPDATE room SET ... WHERE id = 1   (1 kilitli)
T2: UPDATE room SET ... WHERE id = 2   (2 kilitli)
T1: UPDATE room SET ... WHERE id = 2   (T2'yi bekler)
T2: UPDATE room SET ... WHERE id = 1   (T1'i bekler)
```

InnoDB varsayılan ayarda bu döngüyü kendisi algılar ve transaction'lardan birini tamamen geri alır; genellikle daha az satır değiştirmiş olanı seçer. O taraf 1213 numaralı hatayı alır, diğeri devam eder. Beklemek sorunu çözmez, geri alınan transaction'ın baştan çalıştırılması gerekir.

Azaltma yolları:

- Birden çok satır her yerde aynı sırayla, örneğin artan `id` ile kilitlenir.
- Transaction kısa tutulur, içinde ağ çağrısı yapılmaz.
- Uygun indeks eklenir. İndeks yoksa `UPDATE` gereğinden çok satırı tarar ve kilitler.
- Yeniden deneme yazılır: hata yakalanır, kısa bir beklemeden sonra transaction'ın tamamı tekrarlanır ve deneme sayısı sınırlanır.

Yeniden deneme, `@Transactional` metodun dışında olmalıdır; içeride yakalamak işe yaramaz, transaction zaten geri alınmıştır.

Deadlock ile kilit zaman aşımı (lock wait timeout) farklıdır. İkincisinde döngü yoktur, yalnız uzun süren bir transaction beklenir. MySQL'de varsayılan süre 50 saniyedir ve hata yalnız bekleyen komutu geri alır, transaction'ın tamamını değil.
