---
id: java-temelleri
title: Java Temelleri
category: TECHNICAL
license: CC BY 4.0
origin: Yapay zekâ desteğiyle yazıldı, ekipten bir kişi (Ayberk) onayladı
---

# Java Temelleri

## JDK, JRE ve JVM farkı
JVM (Java Virtual Machine) derlenmiş bytecode'u çalıştıran sanal makinedir. JRE (Java Runtime Environment), JVM ile standart sınıf kütüphanesinden oluşan çalışma ortamıdır. JDK (Java Development Kit) buna derleyiciyi (`javac`) ve `jar`, `jshell`, `jdb` gibi geliştirme araçlarını ekler. Kod yazan kişiye JDK gerekir.

`javac Oda.java` komutu kaynak kodu `Oda.class` dosyasına, yani bytecode'a çevirir. Bytecode belli bir işlemciye bağlı değildir; aynı `.class` dosyası Windows'taki ve Linux'taki JVM'de çalışır. JVM'in kendisi ise her işletim sistemi ve işlemci için ayrı derlenir. Taşınabilirliği sağlayan bu ayrımdır.

HotSpot JVM bytecode'u önce yorumlar, sık çalışan metotları JIT (just-in-time) derleyicisiyle çalışma sırasında makine koduna çevirir. Uzun süre çalışan bir sunucunun ilk isteklerden sonra hızlanması bundandır. Bu yüzden "Java yalnızca yorumlanan bir dildir" cevabı eksiktir.

Oracle, Java 11'den beri ayrı bir JRE sunmuyor. Eclipse Temurin gibi bazı dağıtımlar JRE paketi vermeyi sürdürüyor. Uygulamaya özel küçük bir çalışma ortamı `jlink` ile üretilebilir. Java 25 hedefiyle derlenen bir sınıf eski bir JVM'de açılmaz ve `UnsupportedClassVersionError` verir; tersi yönde, eski sürümle derlenen sınıf yeni JVM'de genellikle çalışır.

## İlkel tipler ve sarmalayıcı tipler
Java'da sekiz ilkel tip (primitive type) vardır: `byte`, `short`, `int`, `long`, `float`, `double`, `char`, `boolean`. İlkel bir değişken değerin kendisini tutar ve `null` olamaz. `Integer`, `Long`, `Boolean` gibi sarmalayıcı tipler (wrapper type) ise nesnedir: `null` olabilir ve `List<Integer>` gibi generic yapılarda kullanılır, çünkü `List<int>` yazılamaz.

Derleyici iki yönde de otomatik dönüşüm yapar (autoboxing ve unboxing). İki tuzağı vardır. Birincisi, `null` olan bir `Integer` bir `int` değişkenine atanırsa `NullPointerException` oluşur. İkincisi, `==` sarmalayıcılarda değeri değil referansı karşılaştırır:

```java
Integer a = 127, b = 127;
Integer c = 1000, d = 1000;
a == b;       // true, ikisi de önbellekteki nesne
c == d;       // varsayılan ayarda false, iki ayrı nesne
c.equals(d);  // true
```

`Integer.valueOf`, -128 ile 127 arasındaki değerleri her zaman önbellekten verir; bu yüzden hata küçük sayılarla yapılan testte görünmez. Karşılaştırmada `equals`, soldaki değer `null` olabiliyorsa `Objects.equals` kullanılır.

Zorunlu bir sayı için `int`, "değer yok" durumu anlamlıysa `Integer` seçilir. Para için `double` uygun değildir, çünkü 0.1 + 0.2 tam olarak 0.3 etmez; `BigDecimal` ya da kuruş cinsinden `long` kullanılır.

## String neden değişmezdir
Java'da `String` değişmezdir (immutable): oluşturulduktan sonra içeriği değiştirilemez. `ad.toUpperCase()` var olan nesneyi değiştirmez, sonucu dönüş değeri olarak verir. Dönen değer kullanılmazsa sonuç kaybolur; bu sık görülen bir hatadır.

Değişmezliğin dört yararı vardır. Aynı metin sabitleri (literal) string havuzunda (string pool) tek nesne olarak paylaşılabilir. Nesne birden çok thread arasında kilit olmadan okunabilir. `HashMap` anahtarı olarak güvenlidir, çünkü hash değeri sonradan değişmez. Bir dosya yolu ya da kullanıcı adı denetlendikten sonra başka bir kod tarafından değiştirilemez.

Karşılaştırmada `==` referansa, `equals` içeriğe bakar:

```java
String x = "oda";
String y = new String("oda");
x == y;       // false
x.equals(y);  // true
```

Döngü içinde `sonuc += parca` yazmak her adımda yeni nesne üretir ve önceki metni kopyalar; n parça için toplam iş yaklaşık n² ile büyür. Döngüde `StringBuilder` kullanılır, liste birleştirmek için `String.join` yeterlidir. Tek satırlık `"Oda: " + ad` ifadesinde `StringBuilder` yazmaya gerek yoktur; derleyici bunu verimli biçimde üretir.

## equals ve hashCode sözleşmesi
`equals` iki nesnenin mantıksal olarak eşit olup olmadığını, `hashCode` ise nesnenin hash tabanlı koleksiyonlarda hangi kovada aranacağını belirler. `Object` sınıfındaki `equals` yalnız aynı nesneye `true` verir.

Sözleşmenin temel kuralı şudur: `equals` ile eşit olan iki nesnenin `hashCode` değeri de aynı olmalıdır. Tersi gerekmez; farklı nesneler aynı hash değerini üretebilir, buna çakışma (collision) denir.

Yalnız `equals` ezilirse (override) `HashSet` eşit iki nesneyi farklı kovalara koyabilir ve ikisini de saklar:

```java
Set<Uye> uyeler = new HashSet<>();
uyeler.add(new Uye("ali@example.com"));
uyeler.contains(new Uye("ali@example.com")); // büyük olasılıkla false
```

İkinci tuzak, hash hesabına giren alanı nesne kümeye eklendikten sonra değiştirmektir. Nesne eski hash değeriyle kayıtlı kalır, arama yeni değerle yapılır ve nesne bulunamaz. Bu yüzden eşitlik değişmeyen alanlarla tanımlanır.

`record` türleri bu iki metodu bütün bileşenlerini kullanarak kendiliğinden üretir. JPA entity'lerinde dikkat gerekir: veritabanının ürettiği `id` kayıttan önce `null`'dır, bu yüzden yalnız `id`'den hesaplanan bir hash kayıt sırasında değişir.

## Stack, heap ve parametre geçirme
Java'da her thread'in kendi yığını (stack) vardır. Her metot çağrısı yığına bir çerçeve (frame) ekler; yerel değişkenler ve parametreler bu çerçevede durur, metot bitince çerçeve kalkar. Nesneler ve diziler bütün thread'lerin paylaştığı heap'te yaşar. Metot içinde yazılan `Oda oda = new Oda()` satırında `oda` referansı yığında, nesnenin kendisi heap'tedir. Bir nesnenin alanı olan referans ise o nesneyle birlikte heap'te durur.

Sonlanmayan özyineleme yığını doldurur ve `StackOverflowError` verir. Heap'te yer kalmadığında `OutOfMemoryError` oluşur. İkisi de `Error` türündendir.

Java parametreleri her zaman değer olarak geçirir (pass by value). Nesne gönderildiğinde kopyalanan değer referanstır:

```java
void degistir(List<String> liste) {
    liste.add("Ayşe");          // çağıran bunu görür
    liste = new ArrayList<>();  // çağıranın değişkeni etkilenmez
}
```

İlk satır aynı nesneyi değiştirir, ikinci satır yalnız yerel kopyayı başka bir nesneye yöneltir. "Java nesneleri referansla geçirir" cevabı bu nedenle yanlıştır.

Heap paylaşıldığı için iki thread aynı nesneyi aynı anda değiştirebilir; yerel ilkel değişkenlerde bu sorun olmaz. Bu, servis sınıflarında değişken durum tutmamanın gerekçelerinden biridir.

## Çöp toplayıcı ne zaman devreye girer
Çöp toplayıcı (garbage collector), heap'te artık ulaşılamayan nesnelerin belleğini geri kazanır. Bir nesnenin ulaşılabilir olup olmadığı köklerden (GC roots) başlanarak bulunur: çalışan thread'lerin yerel değişkenleri ve sınıfların statik alanları köktür. Birbirini gösteren iki nesneye kökten yol yoksa ikisi de toplanır; HotSpot'un toplayıcıları referans saymaz, bu yüzden döngüsel referans sızıntı yaratmaz.

Nesnelerin çoğu kısa ömürlü olduğu için G1, Serial, Parallel ve ZGC heap'i genç ve yaşlı kuşaklara ayırır. Genç kuşak sık ve hızlı temizlenir, birkaç toplamadan sağ çıkan nesne yaşlı kuşağa geçer. Java 25'te HotSpot, sunucu sınıfı makinelerde G1 toplayıcısını, küçük makinelerde Serial toplayıcısını seçer. ZGC duraklama süresini çok kısa tutmayı hedefler ve ayrıca açılır.

`System.gc()` yalnızca bir istektir, toplamanın hemen yapılacağı garanti edilmez.

Çöp toplayıcı olması bellek sızıntısını imkânsız kılmaz. Sürekli büyüyen statik bir `Map` ya da thread havuzunda temizlenmeyen bir `ThreadLocal`, kullanılmayan nesneleri ulaşılabilir tutar ve sonunda `OutOfMemoryError` oluşabilir. Dosya ve veritabanı bağlantısı gibi kaynaklar da çöp toplayıcıya bırakılmaz, try-with-resources ile kapatılır.

## Record ne zaman kullanılır
`record`, değişmeyen veri taşımak için kısa bir sınıf tanımıdır. Derleyici özel ve `final` alanları, kurucuyu, erişim metotlarını, `equals`, `hashCode` ve `toString` metotlarını üretir. REST katmanındaki istek ve yanıt nesneleri (DTO) tipik kullanım yeridir.

```java
public record OdaIstegi(String ad, int kapasite) {
    public OdaIstegi {
        if (kapasite < 2) {
            throw new IllegalArgumentException("Kapasite en az 2 olmalı");
        }
    }
}
```

Parametre listesi yazılmayan bu kısa kurucu (compact constructor) alanlar atanmadan önce çalışır, doğrulama için uygundur. Erişim metodunun adı `getAd()` değil `ad()`'dır.

Bir `record` başka bir sınıftan türeyemez ve kendisinden türetilemez, ama arayüz uygulayabilir. Değişmezliği yüzeyseldir (shallow): bileşenlerden biri `ArrayList` ise listenin içi sonradan değiştirilebilir. Bunu önlemek için kurucuda `List.copyOf` ile kopya alınır.

JPA entity'si olarak `record` kullanılamaz; entity sınıfının parametresiz kurucusu olmalı ve `final` olmamalıdır. Buna karşılık sorgu sonucunu taşıyan nesne `record` olabilir. Alanların çoğu sonradan değişecekse ya da kalıtım gerekiyorsa normal sınıf seçilir.

## Stream API nasıl çalışır
Stream, bir veri kaynağındaki elemanlar üzerinde yapılacak işlemleri zincir olarak tanımlar. Stream veri saklamaz ve kaynağı değiştirmez.

```java
List<String> adlar = odalar.stream()
    .filter(oda -> oda.uyeSayisi() < 5)
    .sorted(Comparator.comparing(Oda::ad))
    .map(Oda::ad)
    .toList();
```

`filter`, `map` ve `sorted` ara işlemdir (intermediate operation) ve tembeldir (lazy): uç işlem çağrılana kadar hiçbiri çalışmaz. `toList`, `count`, `forEach` ve `reduce` uç işlemdir (terminal operation). Bir stream bir kez tüketilir; ikinci uç işlem `IllegalStateException` verir.

`map` her elemanı bir değere çevirir. `flatMap` her elemandan bir stream üretip hepsini tek stream'de birleştirir; odaların üyelerini tek listede toplamak için `flatMap` gerekir. `Stream.toList()` (Java 16) değiştirilemeyen liste döndürür.

Lambda içinde dışarıdaki bir listeye eleman eklemek hatalı bir alışkanlıktır; paralel stream'de veri bozulabilir, bunun yerine `collect` veya `toList` kullanılır. Paralel stream her zaman hızlı değildir: küçük veride işi bölmenin maliyeti kazancı aşar, veritabanı çağrısı gibi bekleyen işler ise uygulamanın ortak thread havuzunu (common pool) tutar. Basit bir döngü daha okunaklıysa döngü yazmak doğru seçimdir.

## Optional doğru kullanımı
`Optional<T>`, bir metodun sonuç döndürmeyebileceğini dönüş tipinde açıkça gösterir. Çağıran kişi boş durumu düşünmek zorunda kalır. En uygun yeri `Optional<Oda> findById(Long id)` gibi arama metotlarının dönüş tipidir.

```java
Oda oda = odaDeposu.findById(id)
    .orElseThrow(() -> new OdaBulunamadiException(id));
```

`orElse(x)` ile `orElseGet(() -> x)` arasında önemli bir fark vardır. `orElse` içindeki ifade, değer dolu olsa bile çalıştırılır. İfade veritabanına kayıt atıyorsa istenmeyen bir yan etki oluşur; bu durumda `orElseGet` kullanılır.

Yaygın hatalar şunlardır: `isPresent()` ardından `get()` yazarak `null` denetimini yeniden üretmek, `Optional` dönen metottan `null` döndürmek ve `null` olabilecek bir değer için `Optional.of` çağırmak. Sonuncusu `NullPointerException` verir, doğrusu `Optional.ofNullable` metodudur.

`Optional` sınıf alanı ya da metot parametresi olarak önerilmez; parametrede çağırana fazladan sarma yükü getirir. Liste dönen bir metot da `Optional<List<T>>` yerine boş liste döndürür, çünkü "eleman yok" durumunu boş liste zaten anlatır.

## Thread, yarış durumu ve synchronized
Yarış durumu (race condition), sonucun thread'lerin hangi sırayla çalıştığına bağlı olmasıdır. `sayac++` tek işlem gibi görünür ama üç adımdır: oku, artır, yaz. İki thread aynı anda 4 okursa ikisi de 5 yazar ve bir artış kaybolur.

Java'da başlıca çözümler şunlardır:

- `synchronized` blok aynı kilidi (monitor) kullanan thread'lerden yalnız birini içeri alır ve değişikliğin diğer thread'lerce görülmesini sağlar.
- `AtomicInteger.incrementAndGet()` tek bir sayaç için kilitsiz ve atomik artırma yapar.
- `volatile` görünürlük ve sıralama (happens-before) sağlar: yazılan değeri ve ondan önceki yazmaları sonraki okumalar görür. Kilit sağlamaz, `sayac++` işlemini atomik yapmaz.

En sağlam yol, paylaşılan değişken durumu hiç tutmamaktır. Spring servisleri varsayılan olarak tek örnektir (singleton) ve birçok istek aynı anda aynı nesneyi kullanır. İsteğe ait bir bilgiyi servis sınıfının alanına yazmak, bir kullanıcının verisini diğerine gösterebilir.

`synchronized` yalnız tek JVM içinde geçerlidir. Uygulama iki sunucuda çalışıyorsa "odada yer var mı" denetimini korumaz; bunun için veritabanında satır kilidi ya da koşullu bir `UPDATE` gerekir.
