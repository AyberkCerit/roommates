---
id: koleksiyonlar
title: Java Koleksiyonları
category: TECHNICAL
license: CC BY 4.0
origin: Yapay zekâ desteğiyle yazıldı, ekipten bir kişi (Ayberk) onayladı
---

# Java Koleksiyonları

## List, Set ve Map arasında seçim
Java'da koleksiyon seçimi veriye nasıl erişileceğine göre yapılır.

- `List` elemanların konumunu korur, tekrara izin verir ve elemana sıra numarasıyla erişilir; elemanları büyüklüğe göre kendiliğinden sıralamaz. Odadaki video kuyruğu bir `List` örneğidir: aynı video iki kez eklenebilir ve hangisinin önce geldiği önemlidir.
- `Set` tekrarsız elemanlar tutar. Bir odanın etiketleri `Set` olabilir; aynı etiket ikinci kez eklenirse `add` metodu `false` döndürür.
- `Map` anahtarı değere bağlar. Üyeyi `id` ile sık aramak gerekiyorsa `Map<Long, Uye>` uygundur. `Map`, `Collection` arayüzünden türemez.
- Sıraya giren işler için `Queue` ve `Deque` vardır; `ArrayDeque` hem kuyruk hem yığın olarak kullanılabilir.

Uygulama sınıfı dolaşma sırasını da belirler. `HashSet` ve `HashMap` bu sıra için söz vermez. `LinkedHashSet` ve varsayılan ayarıyla `LinkedHashMap` ekleme sırasını korur. `TreeSet` elemanları, `TreeMap` anahtarları doğal sırasına ya da verilen `Comparator`'a göre sıralı tutar.

Sık görülen hata, "bu eleman var mı" sorusunu büyük bir `List` üzerinde `contains` ile sormaktır. Liste baştan sona taranır; döngü içinde yapılırsa iş n × m karşılaştırmaya çıkar. Elemanların `equals` ve `hashCode` metotları doğru yazılmışsa listeyi önce bir `HashSet`'e almak bunu çözer.

Değişken tipi arayüz olarak yazılır: `List<Oda> odalar = new ArrayList<>()`. Böylece uygulama sınıfı sonradan değişebilir.

## ArrayList ve LinkedList karşılaştırması
`ArrayList` elemanları bir dizide tutar. `LinkedList` çift yönlü bağlı listedir; her eleman, öncekini ve sonrakini gösteren ayrı bir düğüm nesnesindedir.

| İşlem | ArrayList | LinkedList |
|---|---|---|
| `get(i)` | O(1) | O(n) |
| Sona ekleme | Amortize O(1) | O(1) |
| Başa ekleme | O(n) | O(1) |
| Ortaya ekleme | O(n), kaydırma | O(n), konumu bulma |

`ArrayList` dolduğunda daha büyük bir dizi ayırır ve elemanları kopyalar. Tek bir ekleme bu yüzden O(n) sürebilir, ama ekleme başına ortalama maliyet sabittir; amortize O(1) bunu anlatır. Eleman sayısı baştan biliniyorsa `new ArrayList<>(10_000)` ara kopyalamaları önler.

"Araya ekleme çok yapılacaksa LinkedList" cevabı ezberdir. Düğümün yerini bulmak yine O(n)'dir ve düğümler bellekte dağınık olduğu için işlemci önbelleğinden az yararlanılır. Ortaya eklemede `LinkedList` ancak bir `ListIterator` ile dolaşırken bulunulan noktaya ekleme yapılıyorsa sabit zamanlı davranır.

Uygulamada varsayılan seçim `ArrayList`'tir. Baştan ve sondan ekleme çıkarma gerekiyorsa `ArrayDeque` genellikle `LinkedList`'ten hızlıdır, yalnız `null` eleman kabul etmez.

## HashMap nasıl çalışır
`HashMap`, anahtar ve değer çiftlerini kovalardan (bucket) oluşan bir dizide saklar. `put` çağrıldığında anahtarın `hashCode` değeri alınır, üst bitleri alt bitlerle karıştırılır ve kova numarası bulunur. Kovada başka kayıt varsa önce hash değerleri, bunlar aynıysa anahtarlar `equals` ile karşılaştırılır: eşit anahtar bulunursa değeri değişir, bulunmazsa yeni kayıt eklenir. `get` aynı yolu izler.

Varsayılan kapasite 16, doluluk oranı (load factor) 0,75'tir. Kayıt sayısı kapasite × doluluk oranını aşınca, yani varsayılan ayarda 13. kayıtta, dizi iki katına çıkar ve kayıtlar yeniden dağıtılır (resize). Eklenecek kayıt sayısı biliniyorsa `HashMap.newHashMap(1000)` (Java 19) baştan yeterli yer ayırır.

`get` ve `put` işlemleri, `hashCode` anahtarları kovalara iyi dağıtıyorsa ortalama O(1)'dir. Bu koşul söylenmeden verilen "HashMap O(1)'dir" cevabı eksiktir.

`HashMap` bir `null` anahtara ve `null` değerlere izin verir. Bu yüzden `get` metodunun `null` döndürmesi iki anlama gelebilir: anahtar yoktur ya da değeri `null`'dır. Ayrımı `containsKey` yapar.

Dolaşma sırası garanti edilmez, yeniden boyutlandırma sırasında değişebilir. Sınıf thread güvenli de değildir; aynı anda birkaç thread yazarsa kayıt kaybolabilir.

## HashMap'te çakışma ve kötü hashCode
Çakışma (collision), farklı anahtarların aynı kovaya düşmesidir. `hashCode` 32 bitlik bir `int` olduğu ve kova sayısı sınırlı olduğu için kaçınılmazdır. `HashMap` aynı kovaya düşen kayıtları önce bağlı liste olarak tutar.

OpenJDK'da bir kovadaki kayıt sayısı 8'i aşarsa ve tablo en az 64 kovalıysa liste kırmızı-siyah ağaca (red-black tree) çevrilir. Tablo daha küçükse ağaç kurmak yerine tablo büyütülür. Böylece kötü dağılımda arama O(n) yerine O(log n) olabilir; bunun için anahtarların `Comparable` olması ya da hash değerlerinin farklı olması gerekir. Bu sayılar API sözleşmesi değil, uygulama ayrıntısıdır.

En kötü örnek şudur:

```java
@Override
public int hashCode() {
    return 1; // kurala uygun ama bütün kayıtlar tek kovada
}
```

Bu metot `equals` ve `hashCode` sözleşmesini bozmaz, program doğru çalışır, yalnız yavaşlar. `equals` ezilip `hashCode` ezilmezse sonuç daha kötüdür: eşit iki anahtarın hash değeri büyük olasılıkla farklıdır ve kayıt bulunamaz.

İyi bir `hashCode`, `equals` içinde kullanılan alanlardan üretilir: `Objects.hash(ad, tarih)`. Anahtar nesnesi değişmez olmalıdır. Kayıt eklendikten sonra anahtarın alanı değişirse arama yeni hash ile yapılır, kayıt ise eski hash ile durur ve ona ulaşılamaz.

## TreeMap ve sıralı koleksiyonlar
`TreeMap`, anahtarları sıralı tutan ve kırmızı-siyah ağaç (red-black tree) kullanan bir `Map` uygulamasıdır. `get`, `put`, `remove` ve `containsKey` O(log n) sürer. `HashMap` ortalamada daha hızlıdır; `TreeMap` sıra gerektiğinde seçilir.

Sıralı yapının kazandırdığı işlemler `HashMap`'te yoktur:

```java
TreeMap<LocalTime, String> oturumlar = new TreeMap<>();
oturumlar.put(LocalTime.of(9, 0), "Matematik");
oturumlar.put(LocalTime.of(14, 0), "Fizik");

oturumlar.ceilingEntry(LocalTime.of(10, 0));  // 14:00, Fizik
oturumlar.headMap(LocalTime.of(12, 0));       // öğleden önce
```

Sıralama anahtarın doğal sırasına (`Comparable`) ya da kurucuya verilen `Comparator`'a göre yapılır. İkisi de yoksa ekleme sırasında `ClassCastException` oluşur. Doğal sırada `null` anahtar `NullPointerException` verir.

Gözden kaçan nokta, `TreeMap` ve `TreeSet`'in eşitliği `equals` ile değil karşılaştırma sonucuyla belirlemesidir. Karşılaştırma 0 veriyorsa iki anahtar aynı sayılır. Yalnız soyada göre sıralayan bir `Comparator` ile kurulan `TreeSet`, aynı soyadlı iki üyeden birini saklamaz. Çözüm, karşılaştırıcıya ikinci bir ölçüt eklemektir: `comparing(Uye::soyad).thenComparing(Uye::id)`.

## Comparable ve Comparator farkı
`Comparable`, sınıfın kendi doğal sırasını tanımlar ve sınıfın içinde `compareTo` metoduyla uygulanır. `String`, `Integer` ve `LocalDate` buna örnektir. `Comparator` ise sınıfın dışında yazılan bir sıralama kuralıdır; aynı sınıf için birden çok tane olabilir.

```java
List<Oda> sirali = odalar.stream()
    .sorted(Comparator.comparingInt(Oda::uyeSayisi).reversed()
        .thenComparing(Oda::ad))
    .toList();
```

Bu örnek odaları kalabalıktan tenhaya, eşitlikte ada göre sıralar. Sınıfın tek ve tartışmasız bir sırası varsa `Comparable`, sıra ekrana ya da kullanıcıya göre değişiyorsa `Comparator` seçilir. Kaynağı değiştirilemeyen bir sınıfı sıralamak için de `Comparator` gerekir.

Metot negatif, sıfır ya da pozitif bir sayı döndürür. Sık yapılan hata `return a - b;` yazmaktır. Büyük sayılarda `int` taşar: `Integer.MIN_VALUE - 1` pozitif çıkar ve sıralama bozulur. Doğrusu `Integer.compare(a, b)` metodudur.

`compareTo` sonucunun `equals` ile uyumlu olması önerilir. `BigDecimal` bu öneriye uymaz: `1.0` ile `1.00` için `compareTo` 0, `equals` ise `false` verir. Bu iki değer `HashSet`'te iki, `TreeSet`'te tek eleman olur.

## ConcurrentHashMap ne zaman gerekir
`ConcurrentHashMap`, birden çok thread'in aynı anda okuyup yazdığı `Map` içindir. Okumalar genellikle kilit beklemez. OpenJDK'da yazma yalnız ilgili kovayı kilitler, bütün tabloyu kilitlemez. `Collections.synchronizedMap` ise her işlemde tek bir kilit kullanır ve yoğun erişimde beklemeye yol açar.

Tek tek işlemlerin güvenli olması, art arda yazılan iki işlemin birlikte güvenli olduğu anlamına gelmez:

```java
ConcurrentHashMap<String, Integer> sayac = new ConcurrentHashMap<>();

// Hatalı: iki thread aynı anda null görebilir
if (sayac.get(oda) == null) {
    sayac.put(oda, 1);
}

// Doğru: tek atomik işlem
sayac.merge(oda, 1, Integer::sum);
```

`ConcurrentHashMap`'te `merge`, `compute`, `computeIfAbsent` ve `putIfAbsent` atomiktir; aynı metotlar `HashMap`'te atomik değildir. `computeIfAbsent` içindeki işlev kısa olmalıdır ve aynı `Map`'i değiştirmemelidir; bu sırada bazı güncellemeler bekletilebilir.

`ConcurrentHashMap` `null` anahtar ve `null` değer kabul etmez. Dolaşma zayıf tutarlıdır (weakly consistent): `ConcurrentModificationException` vermez, ama dolaşma başladıktan sonraki değişikliği gösterebilir de göstermeyebilir de.

Yalnız tek thread'in kullandığı yerel bir `Map` için `HashMap` yeterlidir. Uygulama birden çok sunucuda çalışıyorsa bellekteki hiçbir `Map` sunucular arasında paylaşılmaz; ortak veri veritabanında ya da Redis gibi bir depoda tutulur.

## Dolaşırken koleksiyonu değiştirmek
Bir koleksiyon `for-each` ile dolaşılırken aynı koleksiyonun `add` ya da `remove` metodunu çağırmak `ConcurrentModificationException` oluşturabilir. Adındaki "concurrent" yanıltıcıdır; hata tek thread'de de oluşur.

```java
for (Uye uye : uyeler) {
    if (uye.pasif()) {
        uyeler.remove(uye); // hatalı
    }
}
```

`ArrayList` ve `HashMap` yapısal değişiklikleri sayan bir sayaç tutar. Dolaşan `Iterator`, sayacın beklediği değerden farklı olduğunu görünce hatayı fırlatır; buna fail-fast davranış denir. Denetim en iyi çabayla yapılır, garanti değildir: sondan bir önceki eleman silinirse `ArrayList` hata vermeden döngüden çıkar ve son eleman hiç işlenmez. Bu yüzden hatanın oluşmaması kodun doğru olduğunu göstermez.

Doğru yollar şunlardır:

- `uyeler.removeIf(Uye::pasif)` en kısa çözümdür.
- Açık bir `Iterator` ile dolaşıp `iterator.remove()` çağırmak.
- Kalacak elemanları stream ile süzüp yeni liste üretmek.

Birden çok thread söz konusuysa `ConcurrentHashMap` ya da `CopyOnWriteArrayList` seçilir. İkincisi her yazmada dizinin tamamını kopyalar, bu nedenle çok okunan ve az değişen küçük listelere uygundur.

## Değiştirilemez koleksiyonlar ve savunmacı kopya
Değiştirilemez (unmodifiable) koleksiyon, `add` ve `remove` gibi çağrılarda `UnsupportedOperationException` fırlatır. Java'da benzer görünen birkaç yol farklı davranır:

- `List.of("a", "b")` değiştirilemez liste üretir ve `null` kabul etmez.
- `List.copyOf(kaynak)` kaynağın o andaki değiştirilemez kopyasını verir; kaynak sonradan değişse de kopya değişmez.
- `Collections.unmodifiableList(kaynak)` kopya değil görünümdür (view). Bu görünümden yazılamaz, ama `kaynak` değişirse değişiklik görünümde de görülür.
- `Arrays.asList(dizi)` sabit boyutludur: `add` hata verir, `set` çalışır ve asıl diziyi de değiştirir.

Savunmacı kopya (defensive copy), sınıfın iç listesini dışarıdan gelecek değişikliğe karşı korur:

```java
public Oda(List<Uye> uyeler) {
    this.uyeler = new ArrayList<>(uyeler);
}

public List<Uye> uyeler() {
    return List.copyOf(uyeler);
}
```

Kopya alınmazsa listeyi veren kod sonradan ekleme yaparak kapasite denetimini aşabilir. `final` bunu önlemez; `final` yalnız değişkenin başka bir listeyi göstermesini engeller, listenin içi değişebilir.

Kopya yüzeyseldir: liste değişmez, ama içindeki `Uye` nesneleri değiştirilebilir türdense alanları hâlâ değişebilir.

## Koleksiyon işlemlerinin zaman karmaşıklığı
Koleksiyon seçimini gerekçelendirmek için temel işlemlerin maliyeti bilinmelidir. Aşağıdaki değerlerde n eleman sayısıdır.

| Yapı | Arama | Ekleme | Silme |
|---|---|---|---|
| `ArrayList` | `get(i)` O(1), `contains` O(n) | Sona amortize O(1), araya O(n) | Sondan O(1), aradan O(n) |
| `HashMap`, `HashSet` | Ortalama O(1) | Ortalama O(1) | Ortalama O(1) |
| `TreeMap`, `TreeSet` | O(log n) | O(log n) | O(log n) |
| `ArrayDeque` | `contains` O(n) | Uçlara amortize O(1) | Uçlardan O(1) |

`HashMap` satırı, hash dağılımının iyi olmasına bağlıdır.

Somut bir örnek: 10.000 davetliden hangilerinin 10.000 kişilik üye listesinde olduğunu bulmak için `List.contains` kullanan iç içe arama en kötü durumda 100 milyon karşılaştırma yapar. Üyeler önce `HashSet`'e alınırsa yaklaşık 10.000 ekleme ve 10.000 arama yeter.

Büyük O gösterimi sabit çarpanları saklar. On elemanlı bir listede düz tarama, hash hesaplamaktan hızlı olabilir. Küçük veride okunaklılık, büyük veride karmaşıklık önceliklidir; emin olunamıyorsa ölçülür.

Koleksiyonu belleğe almadan önce işin veritabanında yapılıp yapılamayacağı da sorulmalıdır. Bütün odaları çekip Java'da süzmek yerine `WHERE` koşulu yazmak hem ağı hem belleği rahatlatır.
