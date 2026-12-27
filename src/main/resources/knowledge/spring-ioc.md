---
id: spring-ioc
title: Spring IoC ve Bağımlılık Enjeksiyonu
category: TECHNICAL
license: CC BY 4.0
origin: Yapay zekâ desteğiyle yazıldı, ekipten bir kişi (Ayberk) onayladı
---

# Spring IoC ve Bağımlılık Enjeksiyonu

## IoC ve bağımlılık enjeksiyonu nedir
Kontrolün tersine çevrilmesi (Inversion of Control, IoC), nesneleri oluşturma ve birbirine bağlama işinin uygulama kodundan alınıp çerçeveye verilmesidir. Bağımlılık enjeksiyonu (Dependency Injection, DI) bunun bir yoludur: sınıf ihtiyacını `new` ile üretmez, dışarıdan alır.

```java
@Service
class OdaServisi {
    private final OdaDeposu odaDeposu;

    OdaServisi(OdaDeposu odaDeposu) {
        this.odaDeposu = odaDeposu;
    }
}
```

Spring'de bu işi IoC kapsayıcısı (container), yani `ApplicationContext` yapar. Uygulama açılırken bean tanımlarını toplar, bağımlılıkları çözer, nesneleri doğru sırayla üretir. Kapsayıcının yönettiği nesneye bean denir. Uygulama kodunda `new OdaServisi(...)` ile oluşturulan nesne bean değildir (`@Bean` metodunun döndürdüğü nesne bunun dışındadır); ona Spring bağımlılık vermez, `@Transactional` gibi özellikler de uygulanmaz.

Kazanç üç yerdedir. Sınıf somut uygulamaya bağlı kalmaz, testte sahte bir `OdaDeposu` verilebilir ve nesnelerin nasıl kurulduğu tek yerde yönetilir.

IoC ile DI aynı şey değildir. IoC genel ilkedir; olayları dinleyen metotların çerçeve tarafından çağrılması da IoC örneğidir. DI bu ilkenin nesne bağlama için kullanılan biçimidir. DI kullanmak için Spring şart değildir, kurucudan nesne almak da DI'dır.

## Constructor injection neden tercih edilir
Spring'de bağımlılık üç yolla verilir: kurucudan (constructor injection), `set` metodundan (setter injection) ve doğrudan alana (field injection). Zorunlu bağımlılıklar için Spring ekibi kurucuyu önerir.

Gerekçeleri şunlardır:

- Alanlar `final` olabilir, nesne kurulduktan sonra bağımlılık değişmez.
- Nesne eksik bağımlılıkla oluşturulamaz. Alan enjeksiyonunda `new OdaServisi()` derlenir ve ilk kullanımda `NullPointerException` verir.
- Birim testinde Spring'e gerek kalmaz: `new OdaServisi(sahteDepo)` yeterlidir.
- Kurucu parametreleri uzadıkça sınıfın çok iş yaptığı görünür. Alan enjeksiyonu bunu saklar.

Sınıfta tek kurucu varsa `@Autowired` yazmak gerekmez; Spring o kurucuyu kullanır. Birden çok kurucu varsa hangisinin kullanılacağı `@Autowired` ile belirtilir; hiçbiri işaretli değilse Spring parametresiz kurucuyu arar.

Setter enjeksiyonu, makul bir varsayılanı olan isteğe bağlı bağımlılıklar içindir. Alan enjeksiyonu test sınıflarında yaygındır, uygulama kodunda ise bağımlılığı gizlediği için önerilmez.

Kurucu enjeksiyonunda iki bean birbirini isterse uygulama açılmaz ve `BeanCurrentlyInCreationException` görülür. Bu bir eksiklik gibi görünse de tasarım sorununu ilk çalıştırmada ortaya çıkarır.

## Bean nasıl tanımlanır: @Component ve @Bean
Bean tanımlamanın iki yaygın yolu vardır. `@Component` sınıfın üstüne yazılır ve Spring onu bileşen taramasıyla (component scan) bulur. `@Service`, `@Repository`, `@Controller` ve `@Configuration` bunun özelleşmiş biçimleridir. `@Bean` ise bir yapılandırma sınıfındaki metoda yazılır; metodun döndürdüğü nesne bean olur.

```java
@Configuration
class ZamanAyari {
    @Bean
    Clock saat() {
        return Clock.systemUTC();
    }
}
```

`Clock` JDK'ya ait olduğu için üstüne `@Component` yazılamaz; kaynağı bizde olmayan sınıflar `@Bean` ile tanımlanır. Oluşturma sırasında koşul ya da ayar gerekiyorsa yine `@Bean` seçilir. Kendi servislerimizde `@Component` ailesi daha kısadır.

`@Repository` yalnız bir etiket değildir: Spring Boot'un JPA kurulumunda bu sınıflardan çıkan JPA hataları Spring'in `DataAccessException` türlerine çevrilir. `@Service` ise ek davranış getirmez, sınıfın rolünü belirtir.

Sık yaşanan sorun, bean'in bulunamamasıdır (`NoSuchBeanDefinitionException`). Spring Boot varsayılan olarak `@SpringBootApplication` sınıfının bulunduğu paketi ve alt paketlerini tarar. Sınıf bu paketin dışında, örneğin kardeş bir paketteyse taranmaz. Çözüm, ana sınıfı ortak kök pakete koymaktır.

## Bean kapsamları ve singleton tuzağı
Bean kapsamı (scope), Spring'in o tanımdan kaç nesne üreteceğini belirler.

- `singleton`: Varsayılandır. Her `ApplicationContext` içinde tek nesne vardır.
- `prototype`: Bean her istendiğinde yeni nesne üretilir.
- `request`, `session`, `application`, `websocket`: Yalnız web uygulamalarında geçerlidir; nesne HTTP isteği, oturum gibi bir süre boyunca yaşar.

Spring'in singleton'ı, Singleton tasarım deseniyle aynı değildir. Desende sınıf JVM'de tek nesneyi kendisi garanti eder. Spring'de sınır kapsayıcıdır; aynı sınıftan iki ayrı bean tanımlanabilir.

Singleton servisler aynı anda birçok isteğe hizmet eder. Bu yüzden isteğe ait veri alanda tutulmaz:

```java
@Service
class OdaServisi {
    private Long aktifKullanici; // hatalı: istekler birbirinin değerini ezer
}
```

Bu değer metot parametresi olarak geçirilir.

İkinci tuzak, singleton bir bean'e prototype bean enjekte etmektir. Enjeksiyon bir kez yapıldığı için singleton hep aynı prototype nesnesini kullanır. Her seferinde yeni nesne gerekiyorsa `ObjectProvider<T>` enjekte edilip `getObject()` çağrılır. Spring, prototype nesneleri oluşturduktan sonra izlemez; `@PreDestroy` metotları çağrılmaz, temizlik kullanan koda kalır.

## Bean yaşam döngüsü
Spring bir singleton bean'i şu sırayla hazırlar:

1. Kurucu çağrılır; kurucu bağımlılıkları bu adımda verilir.
2. Varsa setter ve alan bağımlılıkları enjekte edilir.
3. `@PostConstruct` ile işaretli metot çalışır.
4. Bean gerekiyorsa proxy ile sarılır ve kullanıma açılır.
5. Uygulama kapanırken `@PreDestroy` ile işaretli metot çalışır.

```java
@Component
class YasakliKelimeler {
    private Set<String> kelimeler;

    @PostConstruct
    void yukle() {
        kelimeler = Set.copyOf(dosyadanOku());
    }
}
```

`@PostConstruct`, bağımlılıklar hazır olduktan sonra yapılacak kısa hazırlıklar içindir. Setter ya da alan enjeksiyonu kullanan sınıfın kurucusunda bu bağımlılıklar henüz `null`'dır, bu yüzden hazırlık kurucuya konamaz.

Burada uzun süren ya da dış sisteme bağlı iş yapmak açılışı geciktirir; hata oluşursa uygulama hiç açılmaz. `@PostConstruct` içinde `@Transactional` davranışına da güvenilmez, çünkü proxy henüz devrede değildir. Açılıştan sonra çalışacak iş için `ApplicationReadyEvent` dinlenir ya da `ApplicationRunner` yazılır.

`@PreDestroy` yalnız düzgün kapanışta çalışır. Süreç zorla sonlandırılırsa (`kill -9`) çağrılmaz; veri kaybını önleyen iş buraya bırakılmaz.

## Aynı tipte birden çok bean: @Primary ve @Qualifier
Aynı arayüzü uygulayan iki bean varsa ve bir sınıf arayüzü istiyorsa Spring hangisini vereceğine karar veremeyebilir. Bu durumda uygulama açılışta `NoUniqueBeanDefinitionException` verir.

```java
@Service
class DavetServisi {
    private final BildirimGonderici gonderici;

    DavetServisi(@Qualifier("epostaGonderici") BildirimGonderici gonderici) {
        this.gonderici = gonderici;
    }
}
```

Seçenekler şunlardır:

- `@Primary` bir bean'i varsayılan yapar. Çoğu yer aynı uygulamayı kullanacaksa uygundur.
- `@Qualifier("ad")` enjeksiyon noktasında açık seçim yapar ve `@Primary` seçimine üstün gelir.
- `@Fallback` (Spring Framework 6.2) bir bean'i "başka aday yoksa kullan" diye işaretler.
- `List<BildirimGonderici>` istenirse Spring bu türdeki bütün bean'leri listeye koyar. Her kanala bildirim göndermek için uygundur. `Map<String, BildirimGonderici>` istenirse anahtar bean adıdır.

Başka bir ipucu yoksa ve kod `-parameters` seçeneğiyle derlenmişse (Spring Boot'un Maven ayarı bunu açar) Spring parametre adını bean adıyla eşleştirmeyi de dener. Buna güvenmek kırılgandır; parametreyi yeniden adlandırmak davranışı değiştirebilir.

Hangi uygulamanın kullanılacağı çalışma sırasında, örneğin kullanıcının tercihine göre belirleniyorsa `@Qualifier` işe yaramaz. O durumda `Map` enjekte edilir ve seçim kodda yapılır.

## Spring Boot otomatik yapılandırması nasıl çalışır
Otomatik yapılandırma (auto-configuration), Spring Boot'un sınıf yolundaki kütüphanelere ve ayarlara bakarak makul bean'leri kendisinin tanımlamasıdır. JDBC ya da JPA starter'ı, MySQL sürücüsü ve bağlantı adresi varsa `DataSource`, Spring MVC varsa `DispatcherServlet` elle yazılmadan hazır olur.

`@SpringBootApplication` üç ek açıklamayı birleştirir: `@SpringBootConfiguration`, `@ComponentScan` ve `@EnableAutoConfiguration`. Sonuncusu, kütüphanelerin `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` dosyasında listelediği sınıfları değerlendirir. Bu sınıflar koşulludur:

- `@ConditionalOnClass`: Belirtilen sınıf sınıf yolunda varsa çalışır.
- `@ConditionalOnMissingBean`: Uygulama aynı türden bir bean tanımlamadıysa çalışır.
- `@ConditionalOnProperty`: Bir ayar belirli değerdeyse çalışır.

İkinci koşul önemlidir: kendi `DataSource` bean'imizi yazarsak Boot geri çekilir. Varsayılanı değiştirmek için bütün otomatik yapılandırmayı kapatmak gerekmez.

Beklenmeyen bir bean geldiğinde ya da beklenen gelmediğinde uygulama `--debug` ile başlatılır. Konsola yazılan koşul raporu hangi yapılandırmanın neden uygulandığını ya da atlandığını gösterir. İstenmeyen bir sınıf `@SpringBootApplication(exclude = ...)` ile çıkarılabilir.

Bileşen taraması ile karıştırılmamalıdır: tarama bizim paketlerimizdeki sınıfları bulur, otomatik yapılandırma kütüphanelerin getirdiği koşullu tanımları ekler.

## Profiller ve yapılandırma değerleri
Yapılandırma değerleri koda yazılmaz, dışarıdan verilir; aynı paket geliştirme ve canlı ortamda farklı değerlerle çalışır. Spring Boot değerleri birkaç kaynaktan okur. Öncelik düşükten yükseğe kabaca şöyledir: `application.yml`, profile özel dosya (`application-prod.yml`), ortam değişkenleri, Java sistem özellikleri, komut satırı parametreleri. Bu sırada sonra gelen kaynak öncekini ezer. `spring.datasource.password` ayarı `SPRING_DATASOURCE_PASSWORD` ortam değişkeniyle verilebilir.

Profil (profile), ortama göre açılan ayar ve bean grubudur. `spring.profiles.active=dev` ile etkinleşir; `@Profile("dev")` yazılan bean yalnız o profilde oluşur.

Değer okumanın iki yolu vardır:

```java
@ConfigurationProperties("oda")
record OdaAyarlari(int kapasite, Duration davetSuresi) {}
```

`@Value("${oda.kapasite:5}")` tek bir değer için kısadır, iki noktadan sonrası varsayılandır. `@ConfigurationProperties` birbirine ait değerleri tipli bir nesnede toplar. Sınıf kendiliğinden bean olmaz; ana sınıfa `@ConfigurationPropertiesScan` ya da bir yapılandırma sınıfına `@EnableConfigurationProperties(OdaAyarlari.class)` yazılır. Alanlara `@Min` gibi kısıtlar, sınıfa `@Validated` eklenirse hatalı ayarda uygulama açılmaz. İkiden fazla ilişkili ayar varsa bu yol daha okunaklıdır.

Parola ve anahtarlar depoya yazılmaz, ortam değişkeni ya da sır yöneticisiyle verilir. İş kuralını profile göre değiştirmek (`if (profil == test)`) kötü bir alışkanlıktır; test edilen kod canlıda çalışan kod olmaktan çıkar.

## Spring proxy'leri ve self-invocation
Proxy, Spring'in bir bean'in önüne koyduğu ara nesnedir. `@Transactional`, `@Async` ve `@Cacheable` varsayılan olarak bununla çalışır: çağrı önce proxy'ye gelir, proxy ek işi (örneğin transaction başlatmayı) yapar, sonra asıl metodu çağırır. `@Async` için `@EnableAsync`, `@Cacheable` için `@EnableCaching` de gerekir; yoksa ek açıklama sessizce etkisiz kalır.

İki tür proxy vardır. JDK dinamik proxy arayüz üzerinden çalışır. CGLIB, sınıftan çalışma sırasında bir alt sınıf üretir; Spring Boot varsayılan olarak bunu kullanır. CGLIB alt sınıf ürettiği için `final` sınıflar sarılamaz, `final` ve `private` metotlara ek davranış uygulanamaz.

En sık sorulan sonuç, self-invocation sorunudur:

```java
@Service
class DavetServisi {
    void topluGonder(List<String> adresler) {
        adresler.forEach(this::kaydet); // proxy atlanır
    }

    @Transactional
    void kaydet(String adres) { ... }
}
```

`topluGonder` metodu `kaydet`'i `this` üzerinden çağırır. Çağrı proxy'den geçmediği için `@Transactional` etkisiz kalır ve Spring bu konuda uyarı vermez.

Çözümlerden en temizi `kaydet` metodunu başka bir bean'e taşımaktır. İş tek transaction olabiliyorsa `@Transactional` dış metoda yazılır. `TransactionTemplate` ile sınırı kodda belirtmek de mümkündür. Aynı nedenle `new` ile oluşturulan nesnede bu ek açıklamalar çalışmaz; ortada proxy yoktur.

## Döngüsel bağımlılık nasıl çözülür
Döngüsel bağımlılık (circular dependency), A bean'inin B'ye, B'nin de A'ya ihtiyaç duymasıdır. Kurucu enjeksiyonunda Spring hiçbirini önce üretemez ve açılışta `BeanCurrentlyInCreationException` verir. Setter ya da alan enjeksiyonunda Spring yarım kurulmuş nesneyi vererek döngüyü çözebilir, ama Spring Boot 2.6'dan beri buna varsayılan olarak izin vermez.

Örnek olarak `OdaServisi` oda silinince `OturumServisi`'ni, `OturumServisi` de oda denetimi için `OdaServisi`'ni çağırsın. Çözüm yolları:

- **Ortak işi ayırmak.** Oda denetimi `OdaErisimi` adlı üçüncü bir sınıfa alınır, iki servis de ona bağlanır. Genellikle en temiz yol budur.
- **Bağımlılığın yönünü değiştirmek.** `OturumServisi` oda bilgisini servisten değil doğrudan depodan okur.
- **Olay yayımlamak.** `OdaServisi`, `ApplicationEventPublisher` ile "oda silindi" olayını yayımlar, `OturumServisi` bu olayı dinler. Bağ gevşer, ama akış kodda daha zor izlenir.

`@Lazy` ile bağımlılığı ilk kullanıma kadar ertelemek hatayı susturur, tasarımı düzeltmez. `spring.main.allow-circular-references=true` ayarı da öyledir ve yalnız setter ya da alan enjeksiyonundaki döngüde işe yarar; iki taraf da kurucu kullanıyorsa hata sürer. Döngü çoğu zaman iki sınıfın sorumluluklarının iç içe geçtiğini gösterir; bu yüzden önce sorumluluklar gözden geçirilir.
