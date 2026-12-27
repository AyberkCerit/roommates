# Performans ölçümü

SRS §6.2'deki PRF-01…PRF-04 gereksinimlerinin ölçülmüş sonuçları. Tablolardaki sayıların tamamı **27 Aralık 2026** günü 13:06-13:26 arasında, tek oturumda ve temiz bir veritabanıyla yapılan koşulardandır; ölçülen uygulama `670a2c3` commit'indeki kaynaktan derlenen jar'dır (sonraki commit'ler `src/` altında değişiklik yapmaz). Betikler `perf/`, koşuların ham çıktıları `perf/sonuclar/` klasöründedir.

## Sonuç

| No | Gereksinim (hedef) | Ölçülen | Karar ve pay |
|---|---|---|---|
| PRF-01 | 50 eşzamanlı kullanıcı, 5 dk: isteklerin %95'i 300 ms altında | %95 = 4,9 ms; %99 = 6,3 ms; en yavaş uçta %95 = 6,6 ms; 14.981 istek, hata 0 | **Tuttu**; %95 sınırın ellide birinden az |
| PRF-02 | Sayfa en çok 100 kayıt, varsayılan 20; video kuyruğu en çok 200 | Yük testiyle değil, entegrasyon testleriyle (aşağıda) | **Tuttu** |
| PRF-03 | WebSocket olayı abonelere 500 ms içinde | 50 bağlantı, beş koşu: %99 = 14-39 ms, en çok 17-42 ms. 100 bağlantı: %99 = 48 ms, en çok 68 ms. Ayrı bir ilk koşuda en çok 315 ms görüldü (aşağıda) | **Tuttu**; bu altı koşuda en kötü değer sınırın yedide biri, ilk koşudaki tekil değer yüzde 63'ü |
| PRF-04 | Bir odada en az 50 eşzamanlı WebSocket bağlantısı | 50 bağlantı: beş koşunun her birinde 15.000/15.000 teslim. 100 bağlantı: 30.000/30.000 | **Tuttu**; istenenin iki katı denendi |

Bu ölçüm uygulamanın **kapasite sınırını** göstermez (bkz. [Ölçümün sınırları](#ölçümün-sınırları)).

## Ortam

| | |
|---|---|
| Bilgisayar | Dizüstü, Intel i7-13620H (16 iş parçacığı), 31 GB RAM, NVMe SSD (WD PC SN740 512 GB), şebeke elektriğinde, güç profili `performance` |
| İşletim sistemi | Ubuntu 26.04.1, çekirdek 7.0.0-56; Docker 29.1.3 |
| Uygulama | Temurin JDK 25.0.5, `java -Xmx512m -jar`, profil `prod`; bağlantı havuzu (10) ve Tomcat ayarları varsayılan |
| Veritabanı | `mysql:8.4` (8.4.13) konteyneri, veri diskte adlandırılmış birimde; dayanıklılık varsayılan (`innodb_flush_log_at_trx_commit=1`, `sync_binlog=1`), arabellek havuzu 128 MB |
| Yük aracı | `grafana/k6` imajı (k6 2.4.0), `--network=host` |

**İstemci, uygulama ve veritabanı aynı makineyi paylaşır**, aradaki ağ localhost'tur. Bilgisayar ölçümden yaklaşık 10 dakika önce yeniden başlatılmıştı. Makine ölçüme ayrılmış değildi: masaüstü oturumu, Brave, Claude masaüstü uygulaması, Obsidian ve boşta iki MySQL sunucusu daha açıktı. Her koşudan önceki 10 saniyede makinenin CPU kullanımı ve 1 dakikalık yük ortalaması:

| Koşu | REST | WS 50 (1-5) | WS 100 |
|---|---|---|---|
| CPU | %1 | %1, %7, %8, %4, %3 | %3 |
| Yük ortalaması | 0,40 | 0,19 · 0,28 · 0,35 · 1,87 · 0,82 | 1,20 |

Uygulamanın sınırları (kullanıcı başına 10 bağlantı, `CONNECT` etmemiş 200 bağlantı vb.) varsayılandır. Tek farklı ayar `--roommates.coach.warm-up=false`'tur: koçun dil modeli açılışta yüklenmesin diye (PRF-01 dil modelini kapsam dışı bırakır).

## Veri

`perf/seed.sql` veriyi SQL ile, aritmetikle üretir (her kurulumda aynı; zamanlar çalıştırma anına göre) ve yaklaşık 1 saniyede yükler. İçinde oda olan veritabanında `veritabaninda_oda_var` hatasıyla durur.

| Kayıt | Sayı |
|---|---|
| Kullanıcı (`perf0001`…`perf1000`, parola `Perf.2026!`) | 1.000 |
| Oda (üç tip × iki görünürlük) | 500 |
| Üyelik (kullanıcı başına 3-11, ortalama 7) | 7.037 |
| Mesaj (oda başına 200) | 100.000 |
| Video (izleme odalarında 5-20; 1 numaralı odada 200) | 2.267 |
| Çalışma oturumu / katılım | 668 / 4.008 |
| Mülakat oturumu / geri bildirim | 498 / 664 |

1 numaralı odada 50 üye vardır (uygulamanın izin verdiği en yüksek sayı). Verinin tamamı indeksleriyle yaklaşık 25 MB'tır, yani arabellek havuzuna sığar.

## Yük

**REST (`perf/rest.js`).** 50 sanal kullanıcı, her biri ayrı hesap; istekler arasında 0,5-1,5 saniye (ortalama 1) düşünme süresi; 1 dakika ısınma, ardından 5 dakika ölçüm. Karışım: oda listesi %14, süzgeçli/aramalı liste %10, oda %10, üyeler %10, mesajların ilk sayfası %18, son (derin) sayfası %6, tek mesaj %3, video kuyruğu %7, geçmiş %6, çalışma oturumları %6, mesaj yazma %10. Girişler ölçümden önce tek tek yapılır ve karışıma girmez.

Kullanıcılar, arama ve geçmiş cevabı boş olmayacak biçimde seçilir (iki geçmiş listesi dolu, her arama sonuç veriyor). Her cevabın durum kodu ve gövdesi denetlenir: aramada toplam sayı, bütün odalardan önceden hesaplanan sayıya eşit olmalı ve dönen her oda süzgece uymalı, kullanıcıya görünür olmalıdır; geçmişte mülakat sayısı ve rolleri kullanıcının sahibi ya da moderatörü olduğu odalarla, çalışmalar üyesi olduğu odalarla tutmalıdır. Boş arama ya da geçmiş cevabı ayrıca sayılır; bir tane bile olursa koşu başarısız sayılır.

**WebSocket (`perf/ws.js`).** 1 numaralı odaya 50 farklı üye bağlanıp olaylara abone olur. 5 üye saniyede birer mesajı REST ile 60 saniye boyunca yazar (toplam 300 mesaj). Yazanların beşi de her saniye aynı anda gönderir: yük düzgün yayılmaz, aynı oda kilidine beşerli kümeler hâlinde gelir. Her teslimde iki süre ölçülür: REST isteğinin gönderildiği andan ve olayın `at` alanından abonenin aldığı ana kadar. 100 bağlantılık koşuda oda sınırı 50 üye olduğu için her üye iki bağlantı açar. 50 bağlantılık koşu arka arkaya beş kez yapılmıştır.

> Betiğin ilk sürümü aramayı `name=` parametresiyle gönderiyordu; API'nin parametresi `q`'dur ve tanınmayan parametre yok sayılır. Yani o sürümde ada göre arama hiç ölçülmemiş, denetim de bunu yakalayamamıştı. Aşağıdaki sayılar düzeltilmiş betiktendir.

## Sonuçların ayrıntısı

### REST (süreler ms)

| Uç | İstek | Medyan | %95 | %99 | En çok |
|---|---:|---:|---:|---:|---:|
| **Tümü** | 14.981 | 2,3 | 4,9 | 6,3 | 19,4 |
| `POST …/messages` | 1.434 | 4,5 | 6,6 | 11,8 | 19,4 |
| `GET /api/me/history` | 913 | 3,2 | 5,0 | 5,8 | 16,7 |
| `GET /api/rooms` | 2.158 | 3,0 | 4,9 | 5,6 | 6,4 |
| `GET /api/rooms?…` (süzgeç, arama) | 1.462 | 2,7 | 4,6 | 5,3 | 18,5 |
| `GET …/messages?page=9` | 887 | 2,3 | 3,8 | 4,5 | 14,0 |
| `GET …/members` | 1.515 | 1,8 | 3,4 | 4,3 | 18,4 |
| `GET /api/rooms/{id}` | 1.493 | 1,8 | 3,3 | 4,0 | 18,1 |
| `GET …/messages` | 2.749 | 1,8 | 3,3 | 3,9 | 17,5 |
| `GET /api/study-sessions` | 817 | 1,7 | 3,1 | 3,8 | 18,0 |
| `GET …/videos` | 1.046 | 1,7 | 3,1 | 3,8 | 16,4 |
| `GET …/messages/{id}` | 507 | 1,5 | 2,8 | 3,4 | 4,5 |

- İş hacmi 49,9 istek/sn (düşünme süresinin belirlediği hız), hata oranı 0, 29.962 kontrolün tamamı geçti. Arama ve geçmişin 2.375 cevabının hiçbiri boş değildi.
- Argon2 girişi (ayrı, sırayla 195 giriş; uygun 50 kullanıcı bulunana kadar): medyan 15,7 ms, %95 20,9 ms, %99 24,9 ms, en çok 144,3 ms. Eşzamanlı giriş yükü ölçülmedi.
- Kaynak kullanımı (ölçümün son ~4 dakikası, yaklaşık 5 saniyede bir örnek): uygulama ortalama bir çekirdeğin %7'si (en çok %19), MySQL %6'sı, k6 %3'ü; makinenin tamamı %2. Heap 76-203 MB, süreç belleği (RSS) 814-820 MB, takas 0.

### WebSocket (süreler ms)

| Koşu | Teslim | İstekten: medyan / %95 / %99 / en çok | `at`'ten: medyan / %95 / %99 / en çok |
|---|---|---|---|
| 50 bağlantı, 1 | 15.000 / 15.000 | 9 / 13 / 16 / 18 | 2 / 4 / 4 / 5 |
| 50 bağlantı, 2 | 15.000 / 15.000 | 9 / 13 / 14 / 17 | 2 / 4 / 4 / 5 |
| 50 bağlantı, 3 | 15.000 / 15.000 | 20 / 30 / 35 / 38 | 3 / 6 / 7 / 10 |
| 50 bağlantı, 4 | 15.000 / 15.000 | 23 / 36 / 39 / 40 | 4 / 6 / 7 / 13 |
| 50 bağlantı, 5 | 15.000 / 15.000 | 20 / 31 / 35 / 42 | 4 / 5 / 6 / 8 |
| 100 bağlantı | 30.000 / 30.000 | 24 / 38 / 48 / 68 | 4 / 8 / 10 / 35 |

Bütün aboneler 300 mesajın her birini aldı ve bağlantılar koşu boyunca açık kaldı. Koşular arasında medyan 9 ile 23 ms arasında oynadı; nedeni araştırılmadı. WebSocket koşularında süreç belleği 877-990 MB'a çıktı, takas yine 0.

**Tekrarlanmayan ilk sonuç.** 27 Aralık saat 00:14'te, bu oturumdan önce yapılan 50 bağlantılık ilk koşuda istekten ölçülen %99 = 298 ms, en çok 315 ms idi (hedefin altında). Sonraki koşuların hiçbirinde, bağımsız bir incelemenin beş koşusunda da (%99 14-30 ms, en çok 15-36 ms) görülmedi. O koşudan önce uygulamanın belleğinin bir kısmı takasa atılmış görünüyordu (RSS bir önceki koşunun sonunda ~676 MB, o koşuda ~608 MB); bu yalnız bir gözlemdir: incelemede bellek zorla takasa attırıldı, gecikme yine oluşmadı. Nedeni bilinmiyor; o oturumun ham çıktıları saklanamadı.

## En yavaş sorgular

Hiçbir uç hedefi kaçırmadı. REST koşusunda %95'i en yüksek beş ucun, uygulamanın gerçekten gönderdiği `SELECT`'leri MySQL genel günlüğünden alındı ve `EXPLAIN ANALYZE` ile ölçüldü (`perf/explain.py`; dolu veride, REST koşusunun hemen ardından; her ifade bir kez ısıtılıp 20 kez çalıştırıldı, verilen süre ortancadır). Bütün ifadeler ve planlar `perf/sonuclar/sorgu-planlari.txt` dosyasındadır.

| Uç (%95) | Başlıca ifadeler ve planı | Ortanca süre |
|---|---|---|
| Mesaj yazma (6,6 ms) | Oda kilidi (`SELECT … FOR UPDATE`) ve üyelik okuması birincil/benzersiz anahtarla; ardından `INSERT`, `UPDATE`, `COMMIT` | planlar sabit satır okuması (< 0,01 ms) |
| Geçmiş (5,0 ms) | Mülakat listesi `interview_sessions`'ı tarar (498 satır), çünkü koşul birleştirilen kullanıcı tablolarına yazılır (`i.id = ? OR c.id = ?`). Aynı koşulun sayım sorgusu iki yabancı anahtar indeksini birleştirir | liste 0,63 ms, sayım 0,01 ms |
| Oda listesi (4,9 ms) | `rooms` taranır (500 satır), görünürlük için üyelik benzersiz indeksi, bellekte sıralama; sayfa sayımı aynı taramayı yineler | liste 0,35 ms, sayım 0,29 ms |
| Arama (4,6 ms) | `lower(name) like lower('%java%')` indeks kullanamaz; 500 satır taranır | liste 0,23 ms, sayım 0,17 ms |
| Derin mesaj sayfası (3,8 ms) | `ix_messages_room_sent` tersten okunur, 180 satır atlanır | 0,30 ms |

**Yazmanın veritabanındaki payı** (`performance_schema`, `perf/sonuclar/ifade-istatistikleri-*.txt`): REST koşusunda oda kilidi ortalama 0,06 ms (en çok 0,3), `INSERT` ve `UPDATE` ortalama 0,08 ms'dir. `COMMIT` sayacı okuma işlemlerini de içerdiği için yazmanın payı ondan ayrılamaz (hepsi birlikte ortalama 0,2 ms, en çok 23,5 ms). Mesajların beşerli kümeler hâlinde geldiği WebSocket koşularında ise oda kilidini bekleme belirgindir: REST ile birlikte 3.519 kilit ortalama 4,47 ms, en çok 51,4 ms; REST payı çıkarılınca WebSocket yazmalarında ortalama yaklaşık 8,6 ms. Aynı odaya aynı anda yazmalar sıraya girer; yük altında yazma süresini belirleyecek yer burasıdır.

**Yapılan değişiklik: yok.** İndeks ya da kod değişikliği eklenmedi: planlardaki en yavaş `SELECT` 1 ms'nin altında ve bu veri hacminde ölçülebilir bir kazanç beklenmiyor. Büyümede ilk bakılacak yerler oda listesi/aramasının tam taraması ile geçmişteki mülakat taramasıdır.

## PRF-02'yi gösteren testler

Üst sınır (100) ve varsayılan boy (20) tek yerdedir (`PageQuery`); video sınırı kuyruk servisindedir. Testlerin doğrudan denediği:

| Liste | Varsayılan 20 | `size=101` reddi | Diğer |
|---|---|---|---|
| Odalar | `RoomListIT.list_defaultsToNewestFirstAndSortsByName` | `RoomListIT.list_invalidPage` | |
| Mesajlar | `MessageIT.list_newestFirstAndPaged` | aynı test | |
| Çalışma oturumları | denenmiyor | `StudyPermissionIT.list_invalidParameter` | |
| Mülakat oturumları | denenmiyor | `InterviewPermissionIT.list_invalidParameter` | |
| Geçmiş | denenmiyor | `RoomDeletionIT.history_isPagedNewestFirst_withTheSameNumberOfQueries` | |
| Üyeler | denenmiyor | denenmiyor | `MembershipIT.members_sortedAndPaged` (sayfalama, `size=0` reddi) |
| Davetler | denenmiyor | denenmiyor | `InviteIT.list_newestFirstAndPaged` (sayfalama, `size=0` reddi) |
| Engeller | denenmiyor | denenmiyor | `MembershipIT.bans_listedNewestFirst` (sayfalama) |
| Kullanıcılar | denenmiyor | denenmiyor | `UserListIT.list_sortsByCreatedAtAndPaginates` (sayfalama) |
| Video kuyruğu (en çok 200) | | | `VideoPermissionIT.add_201stVideoIsRejected` |

## Tekrarlama

Depo kök dizininde, Linux'ta. Gerekenler: JDK 25, Docker, `openssl`; `mysql:8.4` ve `grafana/k6` imajları. 33077 ve 8077 portları boş olmalı.

```bash
./mvnw -q -DskipTests package
docker run -d --name roommates-perf-mysql -p 127.0.0.1:33077:3306 -v roommates-perf-db:/var/lib/mysql \
  -e MYSQL_ROOT_PASSWORD=perfroot -e MYSQL_DATABASE=roommates_perf -e MYSQL_USER=perf -e MYSQL_PASSWORD=perf \
  mysql:8.4 --character-set-server=utf8mb4 --collation-server=utf8mb4_0900_ai_ci
until docker exec roommates-perf-mysql mysqladmin ping -h127.0.0.1 --silent; do sleep 2; done
```

İkinci bir terminalde uygulama (tabloları Flyway kurar; `Started RoomMatesApplication` satırını bekleyin):

```bash
DB_URL=jdbc:mysql://127.0.0.1:33077/roommates_perf DB_USERNAME=perf DB_PASSWORD=perf \
JWT_SECRET=$(openssl rand -base64 48) java -Xmx512m -jar target/roommates-0.1.0.jar \
  --spring.profiles.active=prod --server.port=8077 --roommates.coach.warm-up=false
```

İlk terminalde veri ve ölçümler:

```bash
docker exec -i roommates-perf-mysql mysql --default-character-set=utf8mb4 -uperf -pperf roommates_perf < perf/seed.sql
docker run --rm --network=host -v "$PWD/perf:/perf:ro" grafana/k6 run --quiet /perf/rest.js
docker run --rm --network=host -v "$PWD/perf:/perf:ro" grafana/k6 run --quiet /perf/ws.js
docker run --rm --network=host -v "$PWD/perf:/perf:ro" -e CONNECTIONS=100 grafana/k6 run --quiet /perf/ws.js
```

Kısa deneme için `rest.js`'e `-e WARMUP=5s -e DURATION=20s`, `ws.js`'e `-e MESSAGES=10` verin. Bitince uygulamayı Ctrl+C ile durdurup konteyneri ve birimi silin:

```bash
docker rm -f roommates-perf-mysql && docker volume rm roommates-perf-db
```

Windows/macOS (denenmedi): Docker Desktop'ta `--network=host` yerine `-e BASE_URL=http://host.docker.internal:8077` verin; ortam değişkenlerini ve `seed.sql` yönlendirmesini kabuğunuza göre yazın. k6 sanal makinede çalışacağı için "`at` alanından" ölçülen süre saat farkından etkilenebilir.

Sorgu planları için uygulama ve veritabanı açıkken `python3 perf/explain.py`, kaynak örnekleri için koşu sırasında `python3 perf/sample.py <uygulamanın pid'i>` çalıştırın (k6 sütununun dolması için k6 komutuna `--name roommates-perf-k6` ekleyin). İfade istatistikleri MySQL'in `performance_schema.events_statements_summary_by_digest` tablosundan alındı.

## Ölçümün sınırları

- Tek dizüstü, localhost, TLS'siz; gerçek ağ gecikmesi yok ve üç taraf aynı işlemciyi paylaşıyor.
- Yük düşünme süreli ve saniyede ~50 istektir (PRF-01'in tanımı). Uygulamanın kaç istek ya da bağlantıya dayanacağı ölçülmedi.
- REST ve 100 bağlantılık koşu bir kez, 50 bağlantılık WebSocket koşusu beş kez yapıldı. WebSocket koşuları REST koşusundan sonra aynı süreçte yapıldı, ayrıca ısınma uygulanmadı.
- Veri SRS hacmindedir ve bellekte kalacak kadar küçüktür; çok daha büyük veride planlar ve süreler değişir.
- WebSocket ölçümü tek odadadır ve yazmalar beşerli kümeler hâlindedir; birçok odanın aynı anda yayın yaptığı durum ölçülmedi.
- Süre çözünürlüğü WebSocket ölçümünde 1 ms'dir. Koçun (dil modeli) ve video oynatma komutlarının süresi ölçülmedi.
