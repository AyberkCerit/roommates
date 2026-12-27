---
id: nesne-yonelimli
title: Nesne Yönelimli Programlama
category: TECHNICAL
license: CC BY 4.0
origin: Yapay zekâ desteğiyle yazıldı, ekipten bir kişi (Ayberk) onayladı
---

# Nesne Yönelimli Programlama

## Nesne yönelimli programlamanın dört ilkesi
Nesne yönelimli programlama (OOP) dört ilkeyle anlatılır. Mülakatta tanım ezberlemek yerine her birini küçük bir örnekle göstermek beklenir.

- **Kapsülleme (encapsulation):** Nesne kendi durumunu gizler ve kurallarını kendisi korur. `Oda` sınıfında üye listesi `private`'tır, dışarıdan yalnız `uyeEkle` çağrılır ve kapasite orada denetlenir.
- **Soyutlama (abstraction):** Kullanan kişiye ne yapıldığı gösterilir, nasıl yapıldığı gösterilmez. `BildirimGonderici.gonder(alici, mesaj)` çağıran kod e-posta sunucusunu bilmez.
- **Kalıtım (inheritance):** Bir sınıf başka bir sınıfın davranışını devralır ve genişletir. Java'da bir sınıf tek sınıftan türeyebilir, ama birden çok arayüz uygulayabilir.
- **Çok biçimlilik (polymorphism):** Aynı çağrı, nesnenin gerçek tipine göre farklı davranır. `List<BildirimGonderici>` üzerinde dönen döngü, e-posta ve anlık bildirim gönderenleri aynı satırla çalıştırır.

Kapsülleme ile soyutlama sık karıştırılır. Kapsülleme verinin ve kuralların korunmasıyla, soyutlama ise karmaşıklığın bir arayüz arkasında saklanmasıyla ilgilidir. Kalıtım da kod tekrarını azaltmanın tek yolu değildir; ortak davranış çoğu zaman ayrı bir sınıfa alınıp alan olarak kullanılır.

## Kapsülleme pratikte ne sağlar
Kapsülleme (encapsulation), bir nesnenin geçersiz duruma düşmesini engeller. Alanları `private` yapıp her birine `get` ve `set` metodu eklemek tek başına kapsülleme sağlamaz; `setKapasite(-3)` çağrılabiliyorsa kural hâlâ dışarıdadır.

```java
public class Oda {
    private final List<Uye> uyeler = new ArrayList<>();
    private final int kapasite;

    public Oda(int kapasite) {
        if (kapasite < 1) {
            throw new IllegalArgumentException("Kapasite en az 1 olmalı");
        }
        this.kapasite = kapasite;
    }

    public void uyeEkle(Uye uye) {
        if (uyeler.size() >= kapasite) {
            throw new OdaDoluException();
        }
        uyeler.add(uye);
    }

    public List<Uye> uyeler() {
        return List.copyOf(uyeler);
    }
}
```

Burada kapasiteyle ilgili kurallar tek sınıftadır, dışarıdaki kod onları atlayamaz. `uyeler()` metodu listenin kopyasını verir; iç listeyi doğrudan döndürmek, çağıranın `add` ile kuralı aşmasına yol açardı.

Kazanç değişiklikte ortaya çıkar. İç yapı `List` yerine `Set` olursa metotların imzası aynı kaldığı sürece dış kodu değiştirmek gerekmez, kural değişince tek metot düzenlenir. Kuralların servis sınıflarına dağıldığı, entity'lerin yalnız `get` ve `set` taşıdığı yapıya zayıf model (anemic domain model) denir. Küçük projelerde kabul edilebilir, ama aynı kuralın birkaç serviste tekrarlanma riski artar.

## Arayüz ile soyut sınıf farkı
Arayüz (interface) bir sözleşme tanımlar: sınıfın neyi yapabildiğini söyler. Soyut sınıf (abstract class) ise ortak durumu ve kodu olan, yarım bırakılmış bir temel sınıftır.

Java'daki somut farklar şunlardır:

- Bir sınıf birden çok arayüz uygulayabilir, ama yalnız bir sınıftan türeyebilir.
- Soyut sınıfın nesne alanları ve kurucusu olabilir. Arayüzdeki alanlar kendiliğinden `public static final`, yani sabittir ve arayüzün kurucusu yoktur.
- Arayüz metotları gövdesizse `public abstract` sayılır. Java 8'den beri `default` ve `static`, Java 9'dan beri `private` metotlar gövde taşıyabilir.

Bu yüzden "arayüzde kod yazılamaz" cevabı eskimiştir. Bugün asıl fark, arayüzün nesneye ait durum tutamamasıdır.

Seçim için basit bir ölçü: farklı sınıflara ortak bir yetenek veriliyorsa (`Comparable`, `BildirimGonderici`) arayüz, aynı türden sınıflar alan ve akış paylaşıyorsa (`TemelRapor`) soyut sınıf uygundur. Kararsız kalındığında arayüzle başlamak daha esnektir, çünkü sınıfın tek kalıtım hakkını harcamaz. Tek uygulaması olan ve değişmesi beklenmeyen her sınıf için arayüz açmak ise fazladan dosyadan başka bir şey getirmez.

## Kalıtım yerine bileşim
Bileşim (composition), bir sınıfın ihtiyaç duyduğu davranışı başka bir nesneyi alan olarak tutup ona devretmesidir. Kalıtım "bir türüdür" (is-a), bileşim "sahiptir" (has-a) ilişkisini anlatır.

Kalıtım alt sınıfı üst sınıfın iç ayrıntılarına bağlar. Bilinen örnek, ekleme çağrılarını saymak için `HashSet`'ten türemektir. Hem `add` hem `addAll` içinde sayaç artırılırsa `addAll` ile verilen elemanlar iki kez sayılır, çünkü `HashSet.addAll` kendi içinde `add` çağırır. Üst sınıfın bu ayrıntısı değişince alt sınıf sessizce bozulur; buna kırılgan üst sınıf sorunu (fragile base class) denir.

```java
class SayanKume<T> {
    private final Set<T> kume = new HashSet<>();
    private int eklenen;

    boolean add(T eleman) {
        eklenen++;
        return kume.add(eleman);
    }

    boolean addAll(Collection<? extends T> elemanlar) {
        eklenen += elemanlar.size();
        return kume.addAll(elemanlar);
    }
}
```

Bu sınıf `HashSet`'in içinde ne olduğuna bağlı değildir, her eleman bir kez sayılır.

Bileşimin başka yararları da vardır: sınıf yalnız gerekli metotları dışarı açar; içteki nesne kurucudan alınıyorsa başka bir uygulamayla değiştirilebilir ve testte sahtesi verilebilir.

Kalıtım yine de yanlış değildir. Alt tip üst tipin yerine her yerde geçebiliyorsa ve üst sınıf türetilmek için tasarlanmışsa uygundur; uygulamaya özel hata sınıflarını `RuntimeException`'dan türetmek buna örnektir. Yalnız kod tekrarını azaltmak için kalıtım kullanmak ise zayıf bir gerekçedir.

## Overriding ve overloading farkı
Overriding (ezme), alt sınıfın üst tipten gelen bir metodu aynı imzayla yeniden yazmasıdır. Overloading (aşırı yükleme), aynı adlı metotların farklı parametre listeleriyle tanımlanmasıdır.

Hangi metodun çalışacağına farklı zamanlarda karar verilir. Overriding'de seçim çalışma sırasında nesnenin gerçek tipine göre yapılır. Overloading'de ise derleyici, değişkenin bildirilen tipine bakar:

```java
void yaz(Object o) { System.out.println("Object"); }
void yaz(String s) { System.out.println("String"); }

Object deger = "merhaba";
yaz(deger); // "Object" yazar
```

Overriding kuralları: erişim daraltılamaz (`public` metot `protected` yapılamaz), dönüş tipi aynı veya alt tip olabilir, daha geniş bir checked exception bildirilemez. `final` ve `private` metotlar ezilemez. `static` metotlar da ezilmez; alt sınıfta aynı imzayla yazılırsa üsttekini gizler (hiding). Yalnız dönüş tipi farklı iki metot overloading sayılmaz, derleme hatası verir.

`@Override` zorunlu değildir ama her zaman yazılmalıdır. `equals(Uye u)` yazan kişi `equals(Object o)` metodunu ezdiğini sanır, oysa yeni bir overload eklemiştir ve `HashSet` onu çağırmaz. `@Override` bu hatayı derleme sırasında yakalar.

## Polimorfizm pratikte nasıl kullanılır
Polimorfizm (polymorphism), tür denetimiyle dallanan kodu ortadan kaldırmak için kullanılır. Odadaki olayları farklı kanallara gönderen bir servis düşünelim:

```java
interface BildirimGonderici {
    void gonder(String alici, String mesaj);
}

class BildirimServisi {
    private final List<BildirimGonderici> gondericiler;

    BildirimServisi(List<BildirimGonderici> gondericiler) {
        this.gondericiler = gondericiler;
    }

    void duyur(String alici, String mesaj) {
        gondericiler.forEach(g -> g.gonder(alici, mesaj));
    }
}
```

Yeni bir kanal eklemek için `BildirimGonderici` uygulayan bir sınıf yazıp listeye katmak yeter; `BildirimServisi` değişmez. Aynı iş `if (tip.equals("EPOSTA"))` zinciriyle yapılsaydı her yeni kanal servisin içini değiştirirdi. Burada bütün kanallar sırayla çağrılır. Kanallardan yalnız biri, örneğin kullanıcının tercihine göre seçilseydi bu Strategy tasarım deseni olurdu. Spring, bean olarak tanımlanan bütün uygulamaları listeye kendisi doldurabilir.

Her `if` polimorfizm gerektirmez. İki sabit durumdan oluşan ve büyümeyecek bir koşul için ayrı sınıflar açmak kodu dağıtır. Seçenekler bilinen ve kapalı bir kümeyse `sealed` arayüz (Java 17) ile `switch` içinde tip eşleştirme (pattern matching, Java 21) iyi bir alternatiftir: `default` dalı yazılmazsa derleyici bütün alt tiplerin ele alındığını denetler. Yeni tip sık ekleniyorsa arayüz, yeni işlem sık ekleniyorsa `switch` daha rahattır.

## SOLID ilkeleri
SOLID, değişikliği kolay kod için beş tasarım ilkesinin baş harfleridir:

- **S, tek sorumluluk (single responsibility):** Bir sınıfın değişmesi için tek neden olmalıdır. Oda kaydeden sınıf aynı zamanda e-posta şablonu üretmemelidir.
- **O, açık/kapalı (open/closed):** Yeni davranış, çalışan kodu değiştirmeden eklenebilmelidir. Yeni bildirim kanalı yeni bir sınıfla gelir.
- **L, Liskov yerine geçme (Liskov substitution):** Alt tip, üst tipin kullanıldığı her yerde beklentiyi bozmadan çalışmalıdır.
- **I, arayüz ayrımı (interface segregation):** Bir arayüzü kullanan sınıf, çağırmadığı metotlara bağımlı olmamalıdır. On metotlu bir arayüz yerine küçük arayüzler tercih edilir.
- **D, bağımlılığın tersine çevrilmesi (dependency inversion):** İş kuralı somut altyapı sınıfına değil, soyutlamaya bağlanır.

Mülakatta en sık yapılan hata, harfleri açıp örnek vermemektir. Bir ilke seçip ihlalini ve düzeltmesini anlatmak daha güçlü bir cevaptır.

SOLID kural listesi gibi uygulanmaz. Üç metotluk bir sınıfı beş arayüze bölmek okumayı zorlaştırır. İlkelerden yararlanmanın doğru zamanı, aynı yerin farklı nedenlerle tekrar tekrar değiştiğini görmektir. Tek sorumluluk da "her sınıfta tek metot" anlamına gelmez; birlikte değişen metotlar aynı sınıfta kalır.

## Liskov yerine geçme ilkesi
Liskov yerine geçme ilkesi (LSP), üst tiple çalışan kodun alt tip verildiğinde de doğru çalışmasını ister. Derleyicinin kabul etmesi yetmez; davranış da beklentiye uymalıdır.

Bilinen örnek kare ve dikdörtgendir. `Kare` sınıfı `Dikdortgen`'den türer. Kenarlar eşit kalsın diye `setEn` boyu, `setBoy` da eni değiştirir:

```java
void olcekle(Dikdortgen d) {
    d.setEn(5);
    d.setBoy(4);
    // Çağıran 5 x 4 = 20 bekler; Kare'de son çağrı eni de 4 yapar, alan 16 çıkar
}
```

Matematikte her kare bir dikdörtgendir, ama değiştirilebilir nesnelerde kare bu sözleşmeyi bozar. Çözüm, ikisini ortak bir `Sekil` arayüzüne bağlamak ya da nesneleri değişmez yapmaktır.

Günlük kodda ihlalin belirtileri tanıdıktır: ezilen metodun `UnsupportedOperationException` fırlatması, alt sınıfın üst sınıftan daha sıkı girdi istemesi, çağıran kodda `instanceof` ile özel durum aranması. Java'nın kendisinde de benzer bir durum vardır: `List.of(...)` sonucu `List` tipindedir ama `add` çağrısı hata verir. `Collection` belgesi bu işlemleri isteğe bağlı saydığı için sözleşme bozulmuş olmaz, yine de çağıran için sürprizdir.

Kural kısaca şudur: alt tip daha fazlasını isteyemez, daha azını vaat edemez.

## Bağımlılığın tersine çevrilmesi ve test edilebilirlik
Bağımlılığın tersine çevrilmesi ilkesi (dependency inversion principle, DIP), iş kuralının ayrıntıya değil soyutlamaya bağlanmasını söyler. Bağımlılık enjeksiyonu (dependency injection, DI) ise nesnenin ihtiyaç duyduğu şeyi kendisinin oluşturmaması, dışarıdan almasıdır. Biri tasarım ilkesi, diğeri bunu uygulamaya yarayan tekniktir.

```java
class OturumServisi {
    private final Clock saat;

    OturumServisi(Clock saat) {
        this.saat = saat;
    }

    boolean basladiMi(Instant baslangic) {
        return !saat.instant().isBefore(baslangic);
    }
}
```

Sınıf `Instant.now()` çağırsaydı "tam başlangıç anı" durumu güvenilir biçimde test edilemezdi, çünkü saat test çalışırken ilerler. `Clock` dışarıdan geldiği için testte `Clock.fixed(...)` verilir, saat istenen ana sabitlenir ve sonuç her çalıştırmada aynı olur.

DI kullanıp ilkeyi yine de çiğnemek mümkündür. İş kuralı kurucudan `SmtpEpostaIstemcisi` alıyorsa nesne enjekte edilmiştir, ama kural hâlâ somut altyapıya bağlıdır. `BildirimGonderici` arayüzünü almak bağımlılığı çevirir.

Her sınıf için arayüz gerekmez. Dış sistem, saat, rastgelelik ve dosya gibi testte değiştirilmesi gereken noktalar en çok yarar sağlanan yerlerdir. Yalnız hesap yapan bir sınıf doğrudan kullanılabilir.
