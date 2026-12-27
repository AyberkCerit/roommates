---
id: docker-dagitim
title: Docker ve Dağıtım
category: TECHNICAL
license: CC BY 4.0
origin: Yapay zekâ desteğiyle yazıldı, ekipten bir kişi (Ayberk) onayladı
---

# Docker ve Dağıtım

## İmaj ve container farkı
İmaj (image), uygulamayı çalıştırmak için gereken dosyaları ve başlangıç ayarlarını içeren salt okunur pakettir. Container, imajdan başlatılan ve yalıtılmış çalışan süreçtir. İlişki, sınıf ile nesne arasındakine benzer: bir imajdan aynı anda birçok container çalışabilir.

```bash
docker build -t oda-api:1.0 .
docker run -p 8080:8080 oda-api:1.0
```

İlk komut `Dockerfile` dosyasından imaj üretir, ikincisi container başlatır. `-p 8080:8080` içindeki ilk sayı bilgisayarın, ikincisi container'ın portudur. `Dockerfile` içindeki `EXPOSE` portu dışarı açmaz, yalnız hangi portun kullanıldığını belgeler.

Container çalışırken yazılan dosyalar, o yola bir volume bağlanmadıysa imajın üstündeki ince yazılabilir katmana gider ve container silinince kaybolur. Bu yüzden çalışan container'ın içine girip dosya düzeltmek kalıcı bir çözüm değildir; `Dockerfile` değiştirilir ve yeni imaj üretilir.

Docker'ın çözdüğü sorun "bende çalışıyordu" durumudur: Java sürümü, işletim sistemi paketleri ve uygulama birlikte taşınır. Ortam farkı tamamen yok olmaz; ayarlar, veri ve işlemci mimarisi (ARM ile x86) hâlâ farklı olabilir.

İmaj etiketi olarak `latest` yazmak yanıltıcıdır. "En yeni" anlamına geleceği garanti değildir ve hangi sürümün çalıştığını söylemez. Canlı ortamda sürüm numarası kullanılır.

## Container ve sanal makine farkı
Sanal makine (virtual machine) kendi işletim sistemini çekirdeğiyle birlikte çalıştırır; altta bir hypervisor bulunur. Container ise ana makinenin Linux çekirdeğini paylaşan sıradan bir süreçtir. Linux, süreci namespace ile yalıtır (kendi süreç listesi, ağı ve dosya sistemi görünür) ve cgroup ile işlemci ve bellek kullanımını sınırlar.

Bunun sonuçları şunlardır:

- Container süreci çoğunlukla bir saniyeden kısa sürede başlar, sanal makine ise önce işletim sistemini açar. Container'daki Java uygulamasının açılışı ayrıca birkaç saniye sürebilir.
- İmajlar genellikle megabaytlarla, sanal makine diskleri gigabaytlarla ölçülür.
- Aynı sunucuya daha çok container sığar.
- Yalıtım sanal makinede daha güçlüdür. Çekirdekteki bir açık, aynı makinedeki bütün container'ları etkileyebilir.

"Container hafif bir sanal makinedir" cevabı bu yüzden yanlıştır; içinde ayrı bir çekirdek yoktur. Windows ve macOS'ta Docker Desktop, Linux container'larını arka planda çalışan bir Linux sanal makinesinde çalıştırır.

İkisi birbirinin rakibi olmak zorunda değildir. Bulutta container'lar çoğunlukla sanal makinelerin üstünde çalışır: sanal makine müşterileri ayırır, container uygulamaları paketler. Farklı bir işletim sistemi çekirdeği ya da güvenilmeyen kod için güçlü yalıtım gerekiyorsa sanal makine seçilir.

Container varsayılan olarak `root` kullanıcısıyla çalışabilir. `Dockerfile` içinde `USER` ile yetkisiz bir kullanıcıya geçmek, olası bir sızmanın etkisini azaltır.

## İmaj katmanları ve derleme önbelleği
Docker imajı üst üste binen katmanlardan (layer) oluşur. `Dockerfile` içinde dosya sistemini değiştiren `COPY`, `ADD` ve `RUN` komutları yeni katman üretir. Docker derleme sırasında değişmeyen adımları önbellekten alır. Bir adımın girdisi değişirse o adım ve aynı aşamada ondan sonra gelen bütün adımlar yeniden çalışır.

Bu nedenle sıra önemlidir: az değişen adımlar üste, sık değişenler alta yazılır.

```dockerfile
COPY pom.xml mvnw ./
COPY .mvn .mvn
RUN ./mvnw dependency:go-offline
COPY src src
RUN ./mvnw package -DskipTests
```

Bağımlılıklar yalnız `pom.xml` değişince yeniden indirilir. Tek satırda `COPY . .` yazılsaydı bir Java dosyasındaki küçük değişiklik bütün kütüphaneleri baştan indirtirdi.

`.dockerignore` dosyası `target`, `.git` ve `.env` gibi dosyaları derleme bağlamının dışında tutar. Hem önbelleğin gereksiz bozulmasını hem gizli dosyaların imaja girmesini önler.

Katmanlar eklemelidir. Bir katmanda eklenen dosyayı sonraki `RUN rm` komutu imajdan silmez, yalnız gizler; boyut küçülmez ve dosya eski katmandan çıkarılabilir. Bir parola imaja bir kez girdiyse sonraki satırda silmek yetmez, parola değiştirilir. Paket kurulumunda indirme ve temizlik bu yüzden aynı `RUN` satırında yapılır.

## Çok aşamalı derleme (multi-stage build)
Çok aşamalı derleme, tek `Dockerfile` içinde derleme ortamı ile çalışma ortamını ayırır. Her `FROM` yeni bir aşama başlatır; son aşamaya yalnız gereken dosyalar kopyalanır.

```dockerfile
FROM eclipse-temurin:25-jdk AS derleme
WORKDIR /app
COPY . .
RUN ./mvnw package -DskipTests

FROM eclipse-temurin:25-jre
WORKDIR /app
COPY --from=derleme /app/target/oda-api.jar app.jar
USER 1000
ENTRYPOINT ["java", "-jar", "app.jar"]
```

İlk aşamada JDK, Maven ve kaynak kod vardır. Son imaja yalnız JRE ile `jar` dosyası girer. İmaj küçülür, daha hızlı indirilir ve saldırganın kullanabileceği araç sayısı azalır. Kaynak kod da dağıtılmaz.

Çok aşamalı derleme kullanılmazsa `jar` dosyası genellikle bilgisayarda derlenip imaja kopyalanır. O durumda sonuç, derleyen kişinin Java sürümüne bağlı kalır. Çok aşamalı derlemede ortam imajın içinde tanımlıdır.

Örnek kısa tutulmuştur; `COPY . .` yerine önce `pom.xml` kopyalanıp bağımlılıklar ayrı adımda indirilirse önbellekten daha iyi yararlanılır. `-DskipTests` yazılıyorsa testler imaj üretilmeden önce CI hattında çalıştırılmalıdır, yoksa sınanmamış kod yayımlanır.

İlk aşamadaki bir parola son imajın katmanlarına girmez, ama derleme önbelleğinde kalabilir. Derlemede gizli bilgi gerekiyorsa `RUN --mount=type=secret` kullanılır.

## Volume ile kalıcı veri
Container silinince yazılabilir katmanı da silinir. Veritabanı dosyaları gibi kalması gereken veri container'ın dışında, bir volume içinde tutulur.

```yaml
services:
  db:
    image: mysql:8.4
    volumes:
      - db-verisi:/var/lib/mysql

volumes:
  db-verisi:
```

Örnekte parola ayarı yoktur; MySQL imajı `MYSQL_ROOT_PASSWORD` gibi bir ayar verilmeden ilk kurulumu yapmaz. Üç saklama seçeneği vardır. **Volume**, Docker'ın yönettiği depolama alanıdır ve kalıcı uygulama verisi için önerilir. **Bind mount**, bilgisayardaki belirli bir klasörü container'a bağlar; geliştirme sırasında kaynak kodu ya da ayar dosyasını paylaşmak için uygundur, ama o makinenin klasör düzenine bağımlıdır. **tmpfs** yalnız bellekte durur, geçici ve hassas veri içindir.

`docker compose down` container'ları kaldırır, adlandırılmış volume'ler kalır. `docker compose down -v` ise dosyada tanımlı volume'leri de siler; veritabanını kaybetmenin en sık görülen yoludur.

Volume yedek değildir. Disk bozulursa ya da yanlış bir `DELETE` çalışırsa veri gider. Çalışan veritabanının dosyalarını kopyalamak da tutarsız sonuç verebilir; yedek `mysqldump` gibi bir araçla alınır ve geri yüklemesi denenir.

İkinci bir tuzak ilk kurulum ayarlarıdır. MySQL imajı `MYSQL_ROOT_PASSWORD` gibi değişkenleri yalnız veri klasörü boşken uygular. Volume dolduktan sonra bu değeri değiştirmek parolayı değiştirmez.

## Docker Compose ile birden çok servis
Docker Compose, birlikte çalışan container'ları tek bir YAML dosyasında tanımlar. `docker compose up` ağı kurar, servisleri başlatır; projeye yeni katılan kişi veritabanı kurmakla uğraşmaz.

```yaml
services:
  api:
    build: .
    ports: ["8080:8080"]
    environment:
      SPRING_DATASOURCE_URL: jdbc:mysql://db:3306/oda
      SPRING_DATASOURCE_USERNAME: root
      SPRING_DATASOURCE_PASSWORD: ${DB_PASSWORD}
    depends_on:
      db:
        condition: service_healthy
  db:
    image: mysql:8.4
    environment:
      MYSQL_DATABASE: oda
      MYSQL_ROOT_PASSWORD: ${DB_PASSWORD}
    healthcheck:
      test: ["CMD", "mysqladmin", "ping", "-h", "127.0.0.1"]
      interval: 5s
      retries: 20
```

Compose servisleri ortak bir ağa koyar ve servis adını DNS adı yapar. Bu yüzden adres `db:3306` yazılır. Container içinde `localhost` container'ın kendisidir; `localhost:3306` yazmak en sık yapılan bağlantı hatasıdır. Örnekteki `root` kullanıcısı kısalık içindir; canlıda yetkisi sınırlı bir kullanıcı açılır. Servisler birbirine container portuyla ulaşır, `ports` yalnız dışarıdan erişim için gerekir.

Kısa biçimde yazılan `depends_on: [db]` yalnız başlatma sırasını belirler, veritabanının bağlantı kabul etmeye hazır olmasını beklemez. Hazır olmayı beklemek için `healthcheck` ve `condition: service_healthy` birlikte kullanılır.

Dosyanın başındaki `version` alanı artık kullanılmaz, Compose uyarı verir. Compose tek makine içindir; birden çok sunucuya dağıtım, otomatik ölçekleme ve kesintisiz güncelleme gerektiğinde Kubernetes gibi bir düzenleyici (orchestrator) düşünülür.

## Ortam değişkenleri ve sırlar
Aynı imaj geliştirme, test ve canlı ortamda çalışmalıdır; değişen yalnız ayarlardır. Ayarlar imaja gömülmez, çalıştırırken ortam değişkeniyle verilir. Spring Boot `SPRING_DATASOURCE_PASSWORD` değişkenini `spring.datasource.password` ayarına kendiliğinden bağlar.

Sırlar (secret) daha çok dikkat ister. Yapılmaması gerekenler:

- `Dockerfile` içinde `ENV DB_PASSWORD=...` yazmak. Değer imajda kalır, imajı indiren herkes `docker inspect` ile görebilir.
- `ARG` ile parola geçirmek. Derleme geçmişinde (`docker history`) görünebilir.
- `.env` dosyasını Git'e eklemek. Sonradan silmek yetmez, geçmişte durur; sızan parola değiştirilmelidir.

Depoya değerleri boş ya da örnek olan bir `.env.example` konur, gerçek `.env` dosyası `.gitignore` içinde kalır.

Ortam değişkeni de kusursuz değildir. Container'ı inceleme yetkisi olan herkes değeri görebilir ve hata raporlarına karışabilir. Docker Compose `secrets` tanımıyla değeri `/run/secrets/<ad>` dosyası olarak verir; yalnız izin verilen servis okur. Spring Boot bu dosyaları `spring.config.import=configtree:/run/secrets/` ile okuyabilir; dosya adı ayar adı olur, örneğin `spring.datasource.password`. Büyük ortamlarda Vault gibi bir sır yöneticisi kullanılır.

Eksik bir sır uygulamanın açılışta durmasına yol açmalıdır. Koda yazılmış varsayılan bir JWT anahtarıyla çalışmaya devam etmek, eksikliği gizleyen ciddi bir açıktır.

## Sağlık denetimi (health check)
Bir sürecin çalışıyor olması, istek karşılayabildiği anlamına gelmez. Sağlık denetimi (health check) uygulamaya düzenli olarak "hazır mısın" diye sorar.

```dockerfile
HEALTHCHECK --interval=30s --timeout=3s --start-period=40s --retries=3 \
  CMD curl -f http://localhost:8080/actuator/health || exit 1
```

Komut 0 ile biterse container sağlıklı, art arda belirlenen sayıda başarısız olursa `unhealthy` sayılır. `start-period`, açılışı uzun süren uygulamalarda ilk hataların sayılmamasını sağlar. Örnekteki `curl` imajda bulunmalıdır; küçük imajlarda olmayabilir.

Docker, sağlıksız container'ı kendiliğinden yeniden başlatmaz; yalnız durumunu işaretler. `restart: always` süreç sonlandığında çalışır. Docker Swarm sağlıksız container'ın yerine yenisini başlatır. Kubernetes ise `Dockerfile` içindeki `HEALTHCHECK` komutunu kullanmaz; pod tanımındaki `livenessProbe` başarısız olursa container'ı yeniden başlatır.

İki soru ayrılmalıdır. Canlılık (liveness): süreç takıldı mı, yeniden başlatmak gerekir mi? Hazır olma (readiness): şu anda istek gönderilebilir mi? Spring Boot Actuator bunları `/actuator/health/liveness` ve `/actuator/health/readiness` olarak sunabilir.

Canlılık denetimine veritabanını katmak yaygın bir hatadır. Veritabanı bir dakika kesilince bütün kopyalar yeniden başlatılır; sorun çözülmez, büyür. Dış bağımlılık gerekiyorsa hazır olma denetimine konur. Sağlık ucunun ayrıntılı çıktısı herkese açılmaz, sürüm ve altyapı bilgisi sızdırabilir.

## Container içinde Java: bellek ve düzgün kapanma
JVM, container'ın bellek sınırını görür ve en büyük heap boyutunu buna göre seçer. Varsayılan değer sınırın dörtte biridir (`-XX:MaxRAMPercentage=25`); yaklaşık 512 MB'ın altındaki sınırlarda oran daha yüksektir. 1 GB sınırlı bir container'da heap yaklaşık 256 MB olur ve belleğin büyük bölümü boş kalabilir. Değer yükseltilebilir, ama 100 yapılmaz: metaspace, thread yığınları ve doğrudan bellek de yer ister. Toplam kullanım sınırı aşarsa Linux süreci `SIGKILL` ile öldürür ve container 137 (128 + 9) koduyla kapanır; bu durumda Java `OutOfMemoryError` yazamaz. Aynı kod `docker stop` süresi dolunca da görülür, yani 137 tek başına bellek sorununu kanıtlamaz.

Kapanmada `docker stop`, ana sürece `SIGTERM` gönderir, Linux container'larında varsayılan 10 saniye bekler, sonra `SIGKILL` ile sonlandırır. Spring Boot varsayılan ayarda `SIGTERM` alınca yeni istek almayı keser ve süren isteklerin bitmesini bekler (graceful shutdown).

Spring Boot'un kapanma aşaması için varsayılan bekleme süresi 30 saniyedir, yani Docker'ın süresinden uzundur; uzun istekler varsa Compose'da `stop_grace_period` artırılır.

Sinyalin Java'ya ulaşması `ENTRYPOINT` biçimine bağlıdır. Exec biçimi `ENTRYPOINT ["java", "-jar", "app.jar"]`, shell biçimi `ENTRYPOINT java -jar app.jar` diye yazılır. Shell biçiminde ana süreç `sh` olur ve sinyal Java'ya iletilmeyebilir; container bekleme süresi dolunca zorla kapatılır, yarım kalan istekler kesilir. Bu nedenle exec biçimi kullanılır.

Kayıtlar container içinde dosyaya değil standart çıktıya yazılır; `docker logs` onları oradan okur. Varsayılan ayarda container silinince bu kayıtlar da gider; saklanması gerekiyorsa merkezi bir kayıt sistemine aktarılır.
