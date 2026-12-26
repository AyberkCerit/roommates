# Performans ölçümü

SRS §6.2'deki PRF-01…PRF-04 gereksinimlerinin ölçülmüş sonuçları. Sayıların tamamı **27 Aralık 2026** tarihli koşulardandır; ölçülen uygulama `670a2c3` commit'inden derlenen jar'dır. Ölçüm betikleri `perf/` klasöründedir.

## Sonuç

| No | Gereksinim (hedef) | Ölçülen | Karar |
|---|---|---|---|
| PRF-01 | 50 eşzamanlı kullanıcı, 5 dk: isteklerin %95'i 300 ms altında | %95 = 5,0 ms; %99 = 6,6 ms; en yavaş uçta %95 = 6,8 ms; 14.919 istek, hata 0 | **Tuttu** |
| PRF-02 | Sayfa en çok 100 kayıt, varsayılan 20; video kuyruğu en çok 200 | Yük testiyle değil, entegrasyon testleriyle gösterilir (aşağıda) | **Tuttu** |
| PRF-03 | WebSocket olayı abonelere 500 ms içinde | 50 bağlantı: %95 = 62 ms, %99 = 298 ms, en çok 315 ms. 100 bağlantı: %95 = 29 ms, %99 = 46 ms, en çok 57 ms | **Tuttu** |
| PRF-04 | Bir odada en az 50 eşzamanlı WebSocket bağlantısı | 50 bağlantı: 15.000/15.000 teslim. Yedek pay: 100 bağlantı, 30.000/30.000 teslim | **Tuttu** |

Bu yükte bütün hedefler geniş payla tutuyor. Ölçüm uygulamanın **kapasite sınırını** göstermez (bkz. [Ölçümün sınırları](#ölçümün-sınırları)).

## Ortam

| | |
|---|---|
| Bilgisayar | Dizüstü, Intel i7-13620H (16 iş parçacığı), 31 GB RAM, NVMe SSD (WD PC SN740 512 GB), şebeke elektriğinde, güç profili `performance` |
| İşletim sistemi | Ubuntu 26.04.1, çekirdek 7.0.0-56; Docker 29.1.3 |
| Uygulama | Temurin JDK 25.0.5, `java -Xmx512m -jar`, profil `prod`; bağlantı havuzu (10) ve Tomcat ayarları varsayılan |
| Veritabanı | `mysql:8.4` (8.4.13) konteyneri, veri diskte adlandırılmış birimde; dayanıklılık varsayılan (`innodb_flush_log_at_trx_commit=1`, `sync_binlog=1`), arabellek havuzu 128 MB |
| Yük aracı | `grafana/k6` imajı (k6 2.4.0), `--network=host` |

**İstemci, uygulama ve veritabanı aynı makineyi paylaşır**, aradaki ağ localhost'tur. Makine ölçüme ayrılmış değildi: masaüstü oturumu, Brave tarayıcısı, Claude masaüstü uygulaması, boşta model tutan bir Ollama ve boşta iki MySQL sunucusu daha açıktı. REST koşusu başlarken 1 dakikalık yük ortalaması 1,0; bitişte 0,6 idi. WebSocket koşuları başlarken 2,9 (50 bağlantı) ve 4,4 (100 bağlantı) idi.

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

**REST (`perf/rest.js`).** 50 sanal kullanıcı, her biri ayrı hesap; istekler arasında 0,5-1,5 saniye (ortalama 1) düşünme süresi; 1 dakika ısınma, ardından 5 dakika ölçüm. Karışım: oda listesi %14, süzgeçli/aramalı liste %10, oda %10, üyeler %10, mesajların ilk sayfası %18, son (derin) sayfası %6, tek mesaj %3, video kuyruğu %7, geçmiş %6, çalışma oturumları %6, mesaj yazma %10. Her cevabın durum kodu ve gövdesi denetlenir. Girişler ölçümden önce tek tek yapılır ve karışıma girmez.

**WebSocket (`perf/ws.js`).** 1 numaralı odaya 50 farklı üye bağlanıp olaylara abone olur. 5 üye saniyede birer mesajı REST ile 60 saniye boyunca yazar (saniyede 5, toplam 300 mesaj). Her teslimde iki süre ölçülür: REST isteğinin gönderildiği andan ve olayın `at` alanından abonenin aldığı ana kadar. 100 bağlantılık koşuda oda sınırı 50 üye olduğu için her üye iki bağlantı açar.

## Sonuçların ayrıntısı

### REST (süreler ms)

| Uç | İstek | Medyan | %95 | %99 | En çok |
|---|---:|---:|---:|---:|---:|
| **Tümü** | 14.919 | 2,6 | 5,0 | 6,6 | 176,8 |
| `POST …/messages` | 1.413 | 4,5 | 6,8 | 16,3 | 176,8 |
| `GET /api/rooms` | 2.107 | 3,4 | 5,2 | 6,2 | 42,6 |
| `GET /api/rooms?…` (süzgeç, arama) | 1.562 | 3,1 | 4,8 | 5,6 | 43,0 |
| `GET /api/me/history` | 937 | 3,0 | 4,7 | 5,8 | 36,0 |
| `GET …/messages?page=9` | 902 | 2,5 | 4,0 | 4,8 | 33,1 |
| `GET /api/rooms/{id}` | 1.469 | 2,1 | 3,5 | 4,4 | 28,6 |
| `GET …/members` | 1.479 | 2,0 | 3,4 | 4,6 | 23,2 |
| `GET …/messages` | 2.645 | 2,1 | 3,4 | 4,2 | 32,9 |
| `GET /api/study-sessions` | 902 | 2,0 | 3,2 | 3,9 | 25,2 |
| `GET …/messages/{id}` | 486 | 1,7 | 3,1 | 3,6 | 18,2 |
| `GET …/videos` | 1.017 | 1,9 | 3,1 | 3,8 | 18,2 |

- İş hacmi 49,7 istek/sn (düşünme süresinin belirlediği hız), hata oranı 0, 29.838 kontrolün tamamı geçti.
- Argon2 girişi (ayrı, sırayla 50 giriş): medyan 16,1 ms, %95 20,4 ms, %99 89,8 ms, en çok 150,7 ms. Eşzamanlı giriş yükü ölçülmedi.
- Kaynak kullanımı (ölçümün son ~4 dakikası, yaklaşık 5 saniyede bir örnek): uygulama ortalama bir çekirdeğin %9'u (en çok %40), MySQL %6'sı, k6 %3'ü; makinenin tamamı ortalama %5. Uygulamanın heap kullanımı 76-142 MB, süreç belleği (RSS) en çok 677 MB.

### WebSocket (süreler ms)

| Koşu | Teslim | Ölçüm noktası | Medyan | %95 | %99 | En çok |
|---|---|---|---:|---:|---:|---:|
| 50 bağlantı | 15.000 / 15.000 | istek gönderiminden | 13 | 62 | 298 | 315 |
| | | olayın `at` alanından | 2 | 12 | 24 | 293 |
| 100 bağlantı | 30.000 / 30.000 | istek gönderiminden | 9 | 29 | 46 | 57 |
| | | olayın `at` alanından | 2 | 8 | 14 | 21 |

Bütün aboneler 300 mesajın her birini aldı ve bağlantılar koşu boyunca açık kaldı. 50 bağlantılık koşudaki yüksek kuyruk (%99 = 298 ms) hemen ardından, iki kat bağlantıyla yapılan koşuda görülmedi; yani bağlantı sayısından kaynaklanmıyor. Nedeni ayrıca araştırılmadı (her biri tek koşu).

## En yavaş sorgular

Hiçbir uç hedefi kaçırmadı. REST koşusunda %95'i en yüksek beş ucun sorgularına dolu veride `EXPLAIN ANALYZE` ile bakıldı:

| Uç (%95) | Sorgu ve plan | Süre |
|---|---|---|
| Mesaj yazma (6,8 ms) | Oda satırı birincil anahtarla kilitlenir, `INSERT`, `UPDATE`, `COMMIT`. Sorgu planı sorunu yok; koşudaki en uzun `COMMIT` 171,6 ms, en uzun yazma isteği 176,8 ms idi (büyük olasılıkla aynı disk yazımı beklemesi) | `COMMIT` ortalaması 0,2 ms (okuma işlemleri dahil) |
| Oda listesi (5,2 ms) | `rooms` tablosu taranır (500 satır), görünürlük için üyelik benzersiz indeksi, sonra bellekte sıralama; ayrıca sayfa sayımı için aynı tarama | liste 3,6 ms, sayım 0,3 ms |
| Arama (4,8 ms) | `LOWER(name) LIKE '%…%'` indeks kullanamaz; 500 satır taranır | 2,9 ms |
| Geçmiş (4,7 ms) | Mülakat listesinde koşul birleştirilen kullanıcı tablolarına yazıldığı için (`i.id = ? OR c.id = ?`) `interview_sessions` taranır (498 satır) | 0,6 ms |
| Derin mesaj sayfası (4,0 ms) | `ix_messages_room_sent` indeksi tersten okunur; 180 satır atlanır | 0,8 ms |

**Yapılan değişiklik: yok.** İndeks ya da kod değişikliği eklenmedi: en yavaş sorgu birkaç milisaniye ve bu veri hacminde ölçülebilir bir kazanç beklenmiyor. Büyümede ilk bakılacak yerler oda araması ve listesinin tam taraması ile geçmişteki mülakat taramasıdır.

## PRF-02'yi gösteren testler

Üst sınır ve varsayılan boy tek yerdedir (`PageQuery`); davranışı şu entegrasyon testleri korur:

- `RoomListIT.list_defaultsToNewestFirstAndSortsByName` (varsayılan 20), `RoomListIT.list_invalidPage` (`size=0` ve `size=101` red)
- `MessageIT.list_newestFirstAndPaged` (varsayılan 20, 100 kabul, 101 red)
- `StudyPermissionIT.list_filtersSortsAndPages`, `InterviewPermissionIT.list_filtersSortsAndPages` (`size=101` red)
- `RoomDeletionIT.history_isPagedNewestFirst_withTheSameNumberOfQueries` (geçmiş, `size=101` red)
- `MembershipIT.members_sortedAndPaged`, `MembershipIT.bans_listedNewestFirst`, `InviteIT.list_newestFirstAndPaged`, `UserListIT` (sayfalama; bu dört listede 101 ayrıca denenmez, aynı `PageQuery` kuralı geçerlidir)
- `VideoPermissionIT.add_201stVideoIsRejected` (kuyruk sınırı)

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

Sorgu istatistikleri MySQL'in `performance_schema.events_statements_summary_by_digest` tablosundan, CPU ve bellek değerleri `jstat -gc`, `/proc` ve `docker stats` ile alındı.

## Ölçümün sınırları

- Tek dizüstü, localhost, TLS'siz; gerçek ağ gecikmesi yok ve üç taraf aynı işlemciyi paylaşıyor.
- Yük düşünme süreli ve saniyede ~50 istektir (PRF-01'in tanımı). Uygulamanın kaç istek ya da bağlantıya dayanacağı ölçülmedi.
- Her ölçüm bir kez yapıldı; koşular arası oynama bilinmiyor. WebSocket koşuları REST koşusundan sonra aynı süreçte yapıldı, ayrıca ısınma uygulanmadı.
- Veri SRS hacmindedir ve bellekte kalacak kadar küçüktür; çok daha büyük veride planlar ve süreler değişir.
- WebSocket ölçümü tek odadadır; birçok odanın aynı anda yayın yaptığı durum ölçülmedi.
- Süre çözünürlüğü WebSocket ölçümünde 1 ms'dir. Koçun (dil modeli) ve video oynatma komutlarının süresi ölçülmedi.
