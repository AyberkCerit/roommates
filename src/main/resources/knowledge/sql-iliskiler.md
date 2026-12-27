---
id: sql-iliskiler
title: SQL ve İlişkisel Modelleme
category: TECHNICAL
license: CC BY 4.0
origin: Yapay zekâ desteğiyle yazıldı, ekipten bir kişi (Ayberk) onayladı
---

# SQL ve İlişkisel Modelleme

## Birincil, yabancı ve aday anahtar
Aday anahtar (candidate key), bir satırı tek başına belirleyebilen ve fazlalık içermeyen sütun ya da sütun grubudur. `users` tablosunda `id`, `email` ve `username` aday anahtar olabilir. Bunlardan biri birincil anahtar (primary key) seçilir; tekrar edemez ve `NULL` olamaz. Diğerleri `UNIQUE` ve `NOT NULL` kısıtlarıyla korunur; yalnız `UNIQUE` yazılırsa MySQL birden çok `NULL` kabul eder.

Yabancı anahtar (foreign key), başka bir tablodaki satırı gösterir. `room.owner_id`, `users.id` değerini gösterirse veritabanı var olmayan bir kullanıcıyı sahip yapmayı reddeder; buna referans bütünlüğü (referential integrity) denir.

Doğal anahtar (natural key) e-posta gibi gerçek dünyadan gelen değerdir. Yapay anahtar (surrogate key) yalnız kimlik için üretilen değerdir: artan bir sayı ya da UUID. Birincil anahtar olarak genellikle yapay anahtar seçilir, çünkü e-posta değişebilir ve değişince bütün yabancı anahtarların güncellenmesi gerekir. E-posta yine `UNIQUE` ve `NOT NULL` yapılır; yapay anahtar kullanmak bu kısıtları gereksiz kılmaz.

InnoDB tablo satırlarını birincil anahtar sırasına göre saklar (clustered index). Artan sayılar sona eklenir. Rastgele UUID ise araya eklemelere yol açar, daha çok yer kaplar ve bütün ikincil indeksleri büyütür. Buna karşılık UUID istemcide üretilebilir ve tahmin edilmesi zordur; bu, yetki denetiminin yerini tutmaz.

## Normalizasyon: 1NF, 2NF ve 3NF
Normalizasyon, aynı bilginin birden çok yerde tutulmasını önleyen tablo tasarımıdır. Amaç güncelleme, ekleme ve silme tutarsızlıklarını engellemektir.

- **1NF:** Her hücrede tek değer bulunur. `tags = "fizik,matematik"` sütunu buna aykırıdır; etikete göre arama ve sayma zorlaşır.
- **2NF:** 1NF'ye ek olarak anahtar olmayan hiçbir sütun bileşik anahtarın yalnız bir parçasına bağlı olmaz. Anahtarı `(room_id, user_id)` olan üyelik tablosunda `room_name` tutulursa bu sütun yalnız `room_id`'ye bağlıdır; `room` tablosuna taşınır.
- **3NF:** 2NF'ye ek olarak anahtar olmayan bir sütun, anahtar olmayan başka bir sütuna bağlı olmaz. `users` tablosunda `city_id` ile birlikte `city_name` tutmak buna aykırıdır.

İhlalin bedeli somuttur. Oda adı her üyelik satırında duruyorsa adı değiştirmek yüzlerce satırı günceller; biri atlanırsa iki farklı ad kalır.

Denormalizasyon, okuma hızını artırmak için bilinçli tekrar eklemektir. Üye sayısını `room.member_count` sütununda tutmak örnektir. Kazanç ölçülmeden yapılmaz, çünkü sayacı her eklemede ve silmede doğru tutma yükü uygulamaya geçer. Sipariş anındaki fiyatı saklamak ise tekrar sayılmaz: ürünün bugünkü fiyatından farklı, tarihsel bir bilgidir.

## INNER JOIN ve LEFT JOIN farkı
`INNER JOIN` yalnız iki tabloda da eşleşen satırları getirir. `LEFT JOIN` soldaki tablonun bütün satırlarını getirir; sağda eşleşme yoksa sağın sütunları `NULL` olur.

```sql
SELECT r.name, s.start_time
FROM room r
LEFT JOIN study_session s ON s.room_id = r.id;
```

Bu sorgu hiç oturumu olmayan odaları da listeler. `INNER JOIN` yazılsaydı o odalar sonuçta görünmezdi. Eşleşmeyenleri bulmak için `WHERE s.id IS NULL` eklenir: "hiç oturumu olmayan odalar".

En sık tuzak, sağ tablonun koşulunu `WHERE` içine yazmaktır. `LEFT JOIN ... WHERE s.status = 'ACTIVE'` sorgusu, eşleşmeyen satırlarda `s.status` `NULL` olduğu için onları eler ve sorgu `INNER JOIN` gibi davranır. Bütün odalar isteniyorsa koşul `ON` kısmına yazılır: `ON s.room_id = r.id AND s.status = 'ACTIVE'`.

İkinci tuzak satır çoğalmasıdır. Bir odanın 3 üyesi ve 4 videosu varsa iki tabloyu birlikte bağlamak 12 satır üretir ve `COUNT(*)` yanlış çıkar. Ayrı alt sorgularla saymak ya da `COUNT(DISTINCT m.user_id)` kullanmak gerekir.

`RIGHT JOIN`, tabloların yeri değiştirilmiş `LEFT JOIN`'dir. MySQL'de `FULL OUTER JOIN` yoktur; gerektiğinde bir `LEFT JOIN` ile bir `RIGHT JOIN` sorgusu `UNION` ile birleştirilir. `room FULL JOIN ...` yazımı çoğunlukla hata verir; tabloya takma ad verilmemiş ve sütunlar tablo adı olmadan yazılmışsa ise çalışır: `FULL` takma ad sayılır ve `INNER JOIN` sonucu döner.

## İndeks nasıl çalışır, ne zaman kullanılmaz
İndeks, sütun değerlerini sıralı tutan ek bir veri yapısıdır. MySQL'de çoğu indeks B-tree'dir. İndeks yoksa veritabanı bütün satırları okur (full table scan); indeks varsa ağaçta birkaç adımda ilgili satırlara iner. Kitabın sonundaki dizine bakmak gibidir.

İndeks bedavaya gelmez. Her `INSERT` ve `DELETE` ile indeksli sütunu değiştiren her `UPDATE`, indeksi de günceller; disk ve bellek kullanır. Bu nedenle her sütuna indeks eklenmez. Sık süzülen, birleştirmede (`JOIN`) kullanılan ve sıralanan sütunlar adaydır.

İndeks varken kullanılamadığı durumlar:

- Sütuna işlev uygulanması: `WHERE YEAR(created_at) = 2026`. Bunun yerine tarih aralığı yazılır; MySQL 8'de ifadenin kendisi için işlevsel indeks (functional index) de tanımlanabilir.
- Joker karakterle başlayan arama: `LIKE '%fizik'`. `LIKE 'fizik%'` ise indeksten yararlanabilir.
- Tip uyuşmazlığı: metin sütununu sayı ile karşılaştırmak dönüştürmeye yol açar.
- Tablonun küçük olması ya da koşulun satırların büyük kısmını seçmesi. Bu durumda optimizer tam taramayı ucuz bulabilir.

Tahmin yerine ölçüm yapılır. `EXPLAIN`, sorgunun hangi indeksi kullandığını ve kaç satır okumayı beklediğini gösterir; `type` sütununda `ALL` görülmesi tam tarama demektir. Birincil anahtar ve `UNIQUE` kısıtı zaten indeks oluşturur. InnoDB yabancı anahtar sütununda uygun indeks yoksa kendisi ekler.

## Bileşik indekste sütun sırası
Bileşik indeks (composite index) birden çok sütunu belirli bir sırayla içerir. Telefon rehberine benzer: önce soyada, aynı soyadlar içinde ada göre sıralıdır. Soyadı bilen hızlı bulur, yalnız adı bilen bütün rehberi tarar.

```sql
CREATE INDEX idx_message_room_time ON message (room_id, created_at);
```

Bu indeks şu sorgulara yarar: yalnız `room_id` ile süzme, `room_id` ile süzüp `created_at` ile aralık arama ya da sıralama. Yalnız `created_at` ile süzen sorguda ağaçta doğrudan arama yapılamaz. Buna en soldaki önek (leftmost prefix) kuralı denir.

Sıralama seçiminde genel yaklaşım, eşitlikle süzülen sütunları önce, aralıkla süzülen ya da sıralanan sütunu sonra yazmaktır. `(created_at, room_id)` sırası, "42 numaralı odanın son 20 mesajı" sorgusu için kötü bir seçimdir; bütün odaların mesajları zamana göre karışık durur.

`(room_id, created_at)` indeksi varken ayrıca `(room_id)` indeksi eklemek çoğu zaman gereksizdir, çünkü bileşik indeksin ilk sütunu aynı işi görür.

Sorgunun istediği bütün sütunlar indekste varsa veritabanı tabloya hiç gitmez; buna kapsayan indeks (covering index) denir. Her sorguyu kapsamak için indeksleri genişletmek yazma maliyetini artırır, yalnız sık çalışan sorgular için düşünülür.

## Bire çok ilişki
Bire çok ilişkide (one-to-many) bir satır karşı taraftaki birçok satırla ilişkilidir: bir odanın çok sayıda mesajı vardır, bir mesaj tek odaya aittir. Yabancı anahtar "çok" tarafına konur:

```sql
CREATE TABLE message (
    id BIGINT AUTO_INCREMENT PRIMARY KEY,
    room_id BIGINT NOT NULL,
    body VARCHAR(1000) NOT NULL,
    FOREIGN KEY (room_id) REFERENCES room (id) ON DELETE CASCADE
);
```

`room` tablosuna `message_ids` gibi bir liste sütunu koymak yanlıştır; tek değer kuralını bozar ve referans bütünlüğü denetlenemez.

`NOT NULL` ilişkinin zorunlu olduğunu söyler: odasız mesaj olamaz. İlişki isteğe bağlıysa sütun `NULL` kabul eder.

`ON DELETE` davranışı ayrıca seçilir. `CASCADE` oda silinince mesajları da siler. `RESTRICT` mesaj varken odanın silinmesini reddeder. `SET NULL` bağı koparır, satırı bırakır; bunun için sütunun `NULL` kabul etmesi gerekir, örnekteki `NOT NULL` sütunda kullanılamaz. Cascade rahattır, ama yanlış bir silme zincirleme veri kaybına yol açar; değerli kayıtlarda `RESTRICT` ya da silindi işareti (soft delete) düşünülür.

JPA tarafında `@ManyToOne` yabancı anahtarın bulunduğu taraftır ve ilişkinin sahibidir (owning side). `@OneToMany(mappedBy = "oda")` yalnız ters yöndeki görünümdür. Yalnız listeye eleman ekleyip mesajın `oda` alanını ayarlamamak, yabancı anahtarın yazılmamasına yol açar.

## Çoka çok ilişki ve ara tablo
Çoka çok ilişkide (many-to-many) iki tarafın da karşı tarafta birçok kaydı vardır: kullanıcı birçok odaya üye olabilir, odanın birçok üyesi vardır. İlişkisel veritabanında bu doğrudan yazılamaz, araya bir tablo konur:

```sql
CREATE TABLE room_member (
    room_id BIGINT NOT NULL,
    user_id BIGINT NOT NULL,
    role VARCHAR(20) NOT NULL,
    joined_at DATETIME NOT NULL,
    PRIMARY KEY (room_id, user_id),
    FOREIGN KEY (room_id) REFERENCES room (id),
    FOREIGN KEY (user_id) REFERENCES users (id)
);
```

Bileşik birincil anahtar aynı kişinin aynı odaya iki kez eklenmesini engeller. Ayrı bir `id` sütunu tercih edilirse `(room_id, user_id)` için `UNIQUE` kısıtı eklenmelidir; unutulursa tekrar eden üyelikler oluşur.

"Kullanıcının odaları" sorgusu `user_id` ile başlar. Birincil anahtar `room_id` ile başladığından bu sorgu için `user_id` üzerinde ayrı indeks gerekir; InnoDB'de yabancı anahtar bu indeksi sağlar.

JPA'da `@ManyToMany` ara tabloyu gizler. Ara tabloda rol ya da katılma tarihi gibi ek bilgi varsa bu yetmez; `RoomMember` adlı bir entity açılır ve iki `@ManyToOne` ile kurulur. Ek bilgi çoğu zaman sonradan ortaya çıktığı için baştan ara entity kullanmak yaygın bir tercihtir. Etiketler gibi ek bilgisi olmayan ilişkilerde `@ManyToMany` yeterlidir.

## GROUP BY, WHERE ve HAVING
Toplama sorguları (aggregate queries) birden çok satırdan tek değer üretir: `COUNT`, `SUM`, `AVG`, `MIN`, `MAX`. `GROUP BY` hangi satırların birlikte hesaplanacağını belirler.

```sql
SELECT r.id, r.name, COUNT(m.user_id) AS uye_sayisi
FROM room r
LEFT JOIN room_member m ON m.room_id = r.id
WHERE r.archived = FALSE
GROUP BY r.id, r.name
HAVING COUNT(m.user_id) < 5
ORDER BY uye_sayisi DESC;
```

`WHERE` satırları gruplamadan önce süzer, `HAVING` grupları hesaptan sonra süzer. Toplama işlevi `WHERE` içinde kullanılamaz. Toplama gerektirmeyen koşul `WHERE`'e yazılır; böylece daha az satır gruplanır.

`COUNT(*)` satırları, `COUNT(sütun)` ise o sütunun `NULL` olmadığı satırları sayar. Bu örnekte `COUNT(*)` yazılsaydı üyesi olmayan oda 1 görünürdü, çünkü `LEFT JOIN` onun için `NULL` dolu bir satır üretir. `COUNT(m.user_id)` doğru sonucu, yani 0'ı verir.

`SELECT` içinde toplama işlevine girmeyen sütun `GROUP BY` içinde olmalı ya da gruplanan sütunlarla tek değere bağlanmalıdır. MySQL 8.4'te `ONLY_FULL_GROUP_BY` varsayılan olarak açıktır ve kurala uymayan sorguyu reddeder. Boş kümede `SUM` 0 değil `NULL` döner; `COALESCE(SUM(x), 0)` ile düzeltilir.

## Kısıtlar ve uygulama doğrulaması
Kısıt (constraint), veritabanının her yazmada denetlediği kuraldır. Başlıcaları `NOT NULL`, `UNIQUE`, `PRIMARY KEY`, `FOREIGN KEY` ve `CHECK`'tir. MySQL, `CHECK` kısıtını 8.0.16 sürümünden beri uygular; daha eski sürümler yazılan kuralı sessizce yok sayardı.

"Uygulamada zaten denetliyoruz" cevabı yeterli değildir. Kullanıcı adının alınıp alınmadığına bakan kod şöyledir:

```java
if (!kullanicilar.varMi(ad)) {
    kullanicilar.ekle(ad);
}
```

İki istek aynı anda `varMi` çağırıp ikisi de `false` alabilir ve aynı ad iki kez eklenir. `UNIQUE (username)` kısıtı ikinci eklemeyi reddeder. Spring bunu `DataIntegrityViolationException` olarak iletir; uygulama bu hatayı yakalayıp 409 döndürür, yakalamazsa istemci 500 alır.

İki denetim birbirini tamamlar. Uygulama denetimi kullanıcıya anlaşılır mesaj verir, kısıt eşzamanlı isteklere ve elle çalıştırılan SQL'e karşı son güvencedir.

`UNIQUE` kısıtının iki ayrıntısı vardır. MySQL'de `NULL` kabul eden bir `UNIQUE` sütunda birden çok `NULL` bulunabilir. Karşılaştırma sütunun sıralama kuralına (collation) bağlıdır; büyük-küçük harf ayırmayan bir collation'da `Ali` ile `ali` aynı sayılır.

"Bir odada en çok beş üye" gibi başka satırlara bakan kurallar basit bir `CHECK` ile yazılamaz. Bunlar kilit ya da koşullu `UPDATE` ister.

## NULL ile karşılaştırma tuzakları
SQL'de `NULL` "bilinmeyen değer" demektir; sıfır ya da boş metin değildir. Bu yüzden karşılaştırmalar üç sonuç verir: doğru, yanlış, bilinmiyor. `WHERE` yalnız sonucu doğru olan satırları getirir.

`WHERE ended_at = NULL` hiçbir satır döndürmez, çünkü `NULL = NULL` bile bilinmiyor sonucunu verir. Doğrusu `WHERE ended_at IS NULL` koşuludur.

Eşitsizlikte de sürpriz vardır. `WHERE status <> 'FINISHED'` sorgusu `status` değeri `NULL` olan satırları getirmez. Onlar da isteniyorsa `OR status IS NULL` eklenir.

En tehlikeli örnek `NOT IN`'dir:

```sql
SELECT * FROM users
WHERE id NOT IN (SELECT invited_by FROM invitation);
```

Alt sorguda tek bir `NULL` varsa sonuç tamamen boş gelir. Her `id` için "bu değer `NULL`'dan farklı mı" sorusunun cevabı bilinmiyordur. `NOT EXISTS` bu sorunu yaşamaz.

`NULL` toplama işlevlerinde de fark yaratır: `AVG(score)` puanı `NULL` olan satırları hesaba katmaz, paydayı da küçültür. Puanı olmayanlar sıfır sayılacaksa `AVG(COALESCE(score, 0))` yazılır.

Tasarımda değer her zaman biliniyorsa sütun `NOT NULL` yapılır. `NULL`, "henüz bitmedi" gibi gerçek bir anlamı varsa kullanılır.
