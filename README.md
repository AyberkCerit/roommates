# RoomMates

RoomMates, öğrencilerin odalarda buluştuğu bir platformun REST API'sidir. Üç oda türü vardır:

- **İzleme odası (WATCH):** YouTube videoları sıralı bir kuyruğa eklenir.
- **Çalışma odası (STUDY):** Odak ve mola süreli çalışma oturumları açılır; üyeler oturuma katılır ve ortak zamanlayıcıyı görür.
- **Mülakat odası (INTERVIEW):** İki kişi iki turda sırayla mülakatçı ve aday olur, sonunda birbirine geri bildirim bırakır. Mülakatçı, yerelde çalışan bir dil modelinden (mülakat koçu) soru önerisi alabilir.

Her odanın bir sohbeti vardır. Kullanıcı geçmişini görebilir ve hesabını silebilir. Odalar açık ya da özeldir; özel odaya davet koduyla girilir. Ön yüz yoktur; API, Swagger UI ve Postman ile kullanılır. Oda olayları ve ortak video oynatma [WebSocket (STOMP)](#gerçek-zamanlı-websocket) ile canlı gelir; küçük bir [terminal istemcisi](#gerçek-zamanlı-kısmı-gösterme) bunları gösterir. Gümüşhane Üniversitesi YZMSEC319 Sunucu Uygulama Geliştirme dersi projesidir.

**Teknolojiler:** Java 25, Spring Boot 4.1.2, Spring Security (JWT, Argon2id), Spring WebSocket (STOMP), Hibernate / JPA (`EntityManager` ile elle yazılmış repository'ler, Spring Data yok), Flyway, MySQL 8, Spring AI 2.0 ile Ollama, springdoc-openapi, Maven Wrapper.

Ayrıntılar: [gereksinimler (SRS)](docs/srs.md), [tasarım kararları](docs/superpowers/specs/2026-12-24-roommates-final-design.md), [katkı kuralları](CONTRIBUTING.md).

Test sonuçları, ölçümler ve bilinen riskler: [final değerlendirme raporu](docs/final-raporu.md).

## Gerekli yazılımlar

| Yazılım | Gerekli mi | Not |
|---|---|---|
| JDK 25 | Evet | `java -version` ile kontrol edin |
| MySQL Server 8 | Evet | Testler MySQL 8.4 imajını kullanır |
| İnternet | İlk derlemede | Maven ve bağımlılıklar indirilir; Maven'ı ayrıca kurmanız gerekmez (`mvnw`, `mvnw.cmd`) |
| Git Bash | Windows'ta, betikler için | `scripts/*.sh` |
| `curl`, `jq` | Örnek veri betiği için | Git Bash `curl` ile gelir, `jq` ile gelmez: PowerShell'de `winget install jqlang.jq` çalıştırıp Git Bash'i yeniden açın |
| Ollama | Yalnız mülakat koçu için | Yoksa her şey çalışır, koç 503 döner |
| Postman ya da Node.js | İsteğe bağlı | Koleksiyonu çalıştırmak için |
| Node.js 22 ya da yenisi | Canlı olayları göstermek için | `scripts/watch-room.mjs`; paket kurmak gerekmez |
| Docker (Compose ile) | İsteğe bağlı | [Tek komutla kurulum](#docker-ile-kurulum); bu yolda JDK, MySQL ve Maven gerekmez. Testler de kullanır, yoksa [Testleri çalıştırma](#testleri-çalıştırma) |

## Kurulum

Depoyu alın; bundan sonraki komutlar depo kök dizininde çalıştırılır:

```
git clone https://github.com/AyberkCerit/roommates.git
cd roommates
```

### Docker ile kurulum

Yalnız Docker yeter (Windows ve macOS'ta Docker Desktop açık olmalı). Önce ayar dosyasını oluşturun; Linux, macOS, Git Bash ve PowerShell'de aynıdır:

```
cp .env.example .env
```

`.env` dosyasını bir metin düzenleyiciyle açıp üç değeri **tek tırnak içine** yazın: `DB_PASSWORD`, `DB_ROOT_PASSWORD` (ikisi farklı parola) ve `JWT_SECRET` (en az 32 bayt). Rastgele bir değer üretmek için her biri için bir kez, Linux / macOS / Git Bash:

```bash
openssl rand -base64 48
```

Windows PowerShell:

```powershell
$bayt = New-Object byte[] 48
[System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bayt)
[Convert]::ToBase64String($bayt)
```

Sonra uygulamayı ve veritabanını açın:

```
docker compose up --build -d
```

İlk seferde imajlar ve bağımlılıklar indirilir, birkaç dakika sürebilir. `docker compose ps` çıktısında `app` satırı `healthy` olunca hazırdır; <http://localhost:8080/actuator/health> `"status":"UP"` döner. Sorun varsa: `docker compose logs app`.

| Komut | Ne yapar |
|---|---|
| `docker compose down` | Durdurur; veriler kalır |
| `docker compose down -v` | Durdurur ve **veritabanını siler**; indirilen koç modelleri kalır (`--profile ai` ile verilirse onlar da silinir) |
| `docker compose up --build -d` | Yeniden açar; kod değiştiyse imajı yeniler |

Uygulama yalnız bu bilgisayardan, 8080 portundan erişilir; port doluysa `.env`'de `APP_PORT=8081` verin ve bu belgedeki adreslerde de onu kullanın (örnek veri: `BASE_URL=http://localhost:8081 scripts/demo-data.sh`). MySQL dışarıya açılmaz. `.env`'den yalnız `.env.example`'ın "İkisinde de" ve "Yalnız .env" bölümlerindeki değişkenler ile `TZ` (varsayılan `Europe/Istanbul`) ve `SPRING_AI_OLLAMA_BASE_URL` okunur. Aynı adlı bir kabuk değişkeni `.env`'deki değerin önüne geçer.

**`prod` ve `dev`:** yukarıdaki komut [`prod` profiliyle](#canlı-ortam-profili) açar: örnek kullanıcı ve Swagger yoktur; ilk yönetici `admin`, `.env`'de `SEED_ADMIN_PASSWORD` verirseniz oluşur. Deneme ve gösterim için (örnek kullanıcılar, Swagger, Postman koleksiyonu, `scripts/demo-data.sh`) aynı imajı `dev` profiliyle açın:

```
docker compose down
docker compose -f compose.yaml -f compose.dev.yaml up --build -d
```

`dev` kendi veritabanını kullanır (proje adı `roommates-dev`), `prod` verisine karışmaz. Onu durdurmak için aynı dosyaları verin:

```
docker compose -f compose.yaml -f compose.dev.yaml down
```

**Mülakat koçu (isteğe bağlı):** Ollama'yı da konteyner olarak açıp modelleri bir kez indirin (imaj yaklaşık 3,5 GB, modeller 4,5 GB):

```
docker compose --profile ai up --build -d
docker compose --profile ai exec ollama ollama pull qwen3.5:4b
docker compose --profile ai exec ollama ollama pull bge-m3
```

Durdururken de `--profile ai` verin (`docker compose --profile ai down`), yoksa Ollama açık kalır. `dev` için iki `-f` seçeneğini bu komutlara da ekleyin; modeller ortaktır, bu yüzden çıkan `volume ... already exists` uyarısı zararsızdır. Konteynerdeki Ollama bu ayarlarla ekran kartını kullanmaz; yalnız işlemciyle cevap 60 saniyelik sınırı aşıp 503 dönebilir. Bu yol model indirilerek denenmedi.

### Docker'sız kurulum

Docker kullanmıyorsanız aşağıdaki dört adımı izleyin.

### 1. Veritabanı

MySQL sunucusu çalışırken [docs/sql/01-create-db-user.sql](docs/sql/01-create-db-user.sql) içindeki `BURAYA_PAROLA` yer tutucusunu kendi parolanızla değiştirin ve betiği root olarak çalıştırın.

Linux / macOS / Git Bash:

```bash
mysql -u root -p < docs/sql/01-create-db-user.sql
```

Windows PowerShell:

Windows'ta MySQL kurucusu `mysql` komutunu `PATH`'e eklemez. Önce MySQL Server'ın `bin` klasörünü (ör. `C:\Program Files\MySQL\MySQL Server 8.4\bin`) `PATH`'e ekleyip yeni bir pencere açın; ya da komut yerine dosyayı MySQL Workbench'te root bağlantısıyla açıp çalıştırın (*File → Open SQL Script*, sonra *Execute*).

```powershell
cmd /c "mysql -u root -p < docs\sql\01-create-db-user.sql"
```

Betik `roommates` veritabanını ve yalnız ona yetkili `roommates` kullanıcısını oluşturur. Tabloları uygulama açılırken Flyway kurar; Hibernate yalnız doğrular. Değiştirdiğiniz SQL dosyasını commit etmeyin.

### 2. Ortam dosyası (Linux / macOS / Git Bash)

```bash
cp .env.example .env.local
openssl rand -base64 48
```

`.env.local` dosyasında `DB_PASSWORD` alanına 1. adımdaki parolayı, `JWT_SECRET` alanına `openssl` çıktısını yazın. Değerler **tek tırnak içinde** kalsın: betik dosyayı kabuk dosyası olarak okur, tırnaksız bir değerde `$`, `${...}`, boşluk ve `#` değiştirilir. `.env.local` git'e girmez.

### 3. Çalıştırma

Linux / macOS / Git Bash:

```bash
scripts/run-local.sh
```

Betik `.env.local` dosyasını okur, profil verilmemişse `dev` profilini seçer ve uygulamayı başlatır. `dev` profili örnek kullanıcıları oluşturur ve Swagger'ı açar. `Started RoomMatesApplication` satırını görünce uygulama hazırdır. Durdurmak için Ctrl+C.

8080 portu doluysa (Linux / macOS / Git Bash; PowerShell'de önce `$env:SERVER_PORT = '8081'`):

```bash
SERVER_PORT=8081 scripts/run-local.sh
```

Windows PowerShell (`.env.local` okunmaz, değişkenler elle verilir):

```powershell
$bayt = New-Object byte[] 48
[System.Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($bayt)
$env:JWT_SECRET = [Convert]::ToBase64String($bayt)
$env:DB_PASSWORD = 'seçtiğiniz-parola'
$env:SPRING_PROFILES_ACTIVE = 'dev'
.\mvnw.cmd spring-boot:run
```

Bu örnekte `JWT_SECRET` her yeni pencerede değişir, eski token'lar geçersiz olur.

IDE'den (IntelliJ, Spring Tools) çalıştırırken `.env.local` okunmaz: `DB_PASSWORD`, `JWT_SECRET` ve `SPRING_PROFILES_ACTIVE=dev` değerlerini Run Configuration → *Environment variables* alanına girip `RoomMatesApplication` sınıfını çalıştırın.

### 4. Örnek veri (isteğe bağlı)

Uygulama açıkken ikinci bir terminalde (Linux / macOS / Git Bash):

```bash
scripts/demo-data.sh
```

Betik API üzerinden üç kullanıcı (`defne`, `kaan`, `burcu`, parola `Demo.2026!`), sekiz oda, üyeler, davet kodu, video kuyruğu, sohbet mesajları, katılımcılı çalışma oturumları (bitmiş, çalışan, başlamaya hazır) ve mülakat oturumları (planlı, ikinci turda, geri bildirimli tamamlanmış) açar; sonunda kiminle neyin gösterilebileceğini yazar. Gösterim provasından sonra yeniden çalıştırın: betik listedeki istekler aynı cevabı versin diye veriyi toparlar (koçun günde 20 öneri hakkı geri gelmez). Her çalıştırma demo odalarının 30 günlük süresini de yeniden başlatır (her odada bir mesajı yeniden kaydederek). Başka portta `BASE_URL=http://localhost:8081 scripts/demo-data.sh` kullanın. Parolası herkesçe bilinen hesaplar açtığı için localhost dışındaki bir adrese `DEMO_ALLOW_REMOTE=1` verilmeden yazmaz.

## Ortam değişkenleri

| Değişken | Ne zaman gerekir | Varsayılan | Anlamı |
|---|---|---|---|
| `JWT_SECRET` | Her zaman | yok | Token imzalama anahtarı, en az 32 bayt |
| `DB_PASSWORD` | Veritabanı parolalıysa; `prod`'da zorunlu | boş | Veritabanı parolası |
| `DB_URL` | Adres farklıysa; `prod`'da zorunlu | `jdbc:mysql://localhost:3306/roommates` | JDBC adresi |
| `DB_USERNAME` | Kullanıcı farklıysa; `prod`'da zorunlu | `roommates` | Veritabanı kullanıcısı |
| `SPRING_PROFILES_ACTIVE` | Yerelde `dev`, canlıda `prod` | yok (`run-local.sh`: `dev`) | Profil |
| `SEED_ADMIN_PASSWORD` | Canlıda ilk yönetici için | `dev`'de `Admin.2026!`, diğerlerinde yok | Verilmişse ve `admin` yoksa açılışta oluşturulur (8-72 karakter) |
| `SEED_AYSE_PASSWORD` | Yalnız `dev` | `Ayse.2026!` | Örnek kullanıcı parolası |
| `SEED_MEHMET_PASSWORD` | Yalnız `dev` | `Mehmet.2026!` | Örnek kullanıcı parolası |
| `SEED_INACTIVE_PASSWORD` | Yalnız `dev` | `Pasif.2026!` | Devre dışı örnek hesabın parolası |
| `CORS_ALLOWED_ORIGINS` | Tarayıcı istemcisi varsa | boş (hiçbiri) | İzin verilen kaynaklar, virgülle ayrılmış |
| `SERVER_PORT` | 8080 doluysa | `8080` | Uygulamanın portu |
| `SPRING_AI_OLLAMA_BASE_URL` | Ollama başka yerdeyse | `http://localhost:11434` | Ollama adresi |

Aşağıdaki ayarlar `application.yml`'dedir; gerekirse ortam değişkeniyle ezilir (ör. `ROOMMATES_ROOMS_INACTIVE_DAYS=60`) ya da `java -jar` komutuna eklenir (`--roommates.rooms.inactive-days=60`):

| Ayar | Varsayılan | Anlamı |
|---|---|---|
| `roommates.study.tick-delay` | `1s` | Biten oturumları kapatan ve evre değişimini duyuran görevin sıklığı; `-` kapatır |
| `roommates.rooms.inactive-days` | `30` | Bu kadar gündür etkinlik görmeyen oda silinir; en az 1 |
| `roommates.rooms.cleanup-cron` | `0 30 3 * * *` | Temizliğin zamanı (UTC); `-` kapatır |
| `roommates.realtime.heartbeat` | `10s` | Sunucunun ve istemciden beklenen kalp atışı aralığı |
| `roommates.realtime.connect-timeout` | `10s` | Bu sürede `CONNECT` göndermeyen bağlantı kapatılır |
| `roommates.realtime.max-connections` | `1000` | Toplam WebSocket bağlantısı |
| `roommates.realtime.max-pending-connections` | `200` | Bunların henüz `CONNECT` etmemiş olanları |
| `roommates.realtime.max-connections-per-user` | `10` | Bir kullanıcının bağlantısı |
| `roommates.realtime.max-subscriptions` | `50` | Bir bağlantının aboneliği |
| `roommates.realtime.closing-hold` | `15s` | Sunucunun kapattığı bağlantı bu süre daha toplam ve kullanıcı sınırından sayılır |
| `roommates.realtime.send-buffer-size` | `64KB` | Bir bağlantı için bekleyen gönderim; aşan istemci bırakılır |

Hiçbir değer `${` içeremez; uygulama böyle bir veritabanı, JWT ya da örnek kullanıcı değeriyle açılmaz. Sırları repoya koymayın.

## Adresler

| Ne | Adres | Erişim |
|---|---|---|
| API | `http://localhost:8080/api/...` | Token gerekli (`/api/auth/**` hariç) |
| Swagger UI | `http://localhost:8080/swagger-ui.html` | Herkese açık, yalnız `dev` |
| OpenAPI JSON | `http://localhost:8080/v3/api-docs` | Herkese açık, yalnız `dev` |
| WebSocket (STOMP) | `ws://localhost:8080/ws` | CONNECT karesinde token |
| Sağlık | `http://localhost:8080/actuator/health` | Herkese açık; ayrıntıyı yalnız `dev` profilinde ADMIN görür |
| Uygulama bilgisi | `http://localhost:8080/actuator/info` | Herkese açık |
| Metrikler | `http://localhost:8080/actuator/metrics` | Yalnız ADMIN |

## Örnek kullanıcılar

`dev` profilinde açılışta oluşturulur; hesap zaten varsa dokunulmaz. Yalnız yerel denemeler içindir.

| Kullanıcı | Parola | Platform rolü | Not |
|---|---|---|---|
| `admin` | `Admin.2026!` | USER, ADMIN | Kullanıcı yönetimi, actuator, oda silme |
| `ayse` | `Ayse.2026!` | USER | |
| `mehmet` | `Mehmet.2026!` | USER | |
| `pasif` | `Pasif.2026!` | USER | Devre dışı: doğru parolayla bile 401 |

Yeni hesap herkes tarafından `POST /api/auth/register` ile açılabilir (`username`, `email`, `displayName`, `password`).

## Giriş ve token

Linux / macOS / Git Bash:

```bash
curl -s -X POST http://localhost:8080/api/auth/login \
  -H 'Content-Type: application/json' \
  -d '{"username":"ayse","password":"Ayse.2026!"}'
```

Windows PowerShell:

```powershell
Invoke-RestMethod -Method Post -Uri http://localhost:8080/api/auth/login -ContentType 'application/json' -Body '{"username":"ayse","password":"Ayse.2026!"}'
```

Cevaptaki `accessToken` 60 dakika geçerlidir ve sonraki isteklerde `Authorization: Bearer <token>` başlığıyla gönderilir.

**Swagger:** `POST /api/auth/login` isteğini çalıştırın, `accessToken` değerini kopyalayın, sağ üstteki **Authorize** düğmesine yalnız token'ı yapıştırın (`Bearer` yazmadan).

**Postman:**

1. *Import* ile [koleksiyonu](postman/RoomMates.postman_collection.json) ve [ortam dosyasını](postman/RoomMates-local.postman_environment.json) seçin.
2. Sağ üstten **RoomMates Local** ortamını seçin. Port farklıysa `baseUrl` değerini değiştirin.
3. Koleksiyonda *Run* deyin; klasörler sırayla çalışır. İlk klasör giriş yapıp token değişkenlerini doldurur, son klasör koşunun açtıklarını siler; geride yalnız koçun çağrı kayıtları (günlük sınır için) kalır. Ollama yoksa mülakat koçu istekleri atlanır.

Koleksiyon `dev` profilini ve varsayılan örnek parolaları bekler. Silme ve geçmiş isteklerini yalnız koşunun açtığı hesaplarla yapar. Kendi isteklerinizde *Authorization → Bearer Token* alanına `{{tokenAyse}}` yazabilirsiniz.

Aynı koşu komut satırından (Node.js ister):

```bash
npx newman@6.2.3 run postman/RoomMates.postman_collection.json -e postman/RoomMates-local.postman_environment.json
```

Port farklıysa komutun sonuna `--env-var baseUrl=http://localhost:8081` ekleyin.

Listeler sayfa nesnesi döner (`content`, `page`, `size`, `totalElements`, `totalPages`); `page` 0'dan başlar, `size` en çok 100'dür. Video kuyruğu tek liste olarak döner.

Hatalar aynı gövdeyle döner; doğrulama hatalarında ayrıca `fieldErrors` bulunur:

```json
{
  "timestamp": "2026-11-20T14:03:12.481Z",
  "status": 404,
  "error": "Not Found",
  "message": "Oda bulunamadı: id=42",
  "path": "/api/rooms/42"
}
```

## Sohbet, çalışma, mülakat ve geçmiş

Alanların ve cevapların tamamı Swagger'dadır.

| İstek | Ne yapar |
|---|---|
| `GET`, `POST /api/rooms/{roomId}/messages` | Mesajlar (en yeni önce, sayfalı); yeni mesaj `{"content"}`, 1-1000 karakter |
| `GET`, `PATCH`, `DELETE /api/rooms/{roomId}/messages/{messageId}` | Tek mesaj; yazarı düzenler; yazarı, moderatör veya sahip siler |
| `PATCH /api/study-sessions/{id}` `{"status":"RUNNING"}` | Oturumu başlatır; bir odada aynı anda tek oturum çalışır (ikincisi 409). Süre dolunca kendiliğinden biter |
| `POST`, `GET /api/study-sessions/{id}/participants` | Oturuma katılma; katılımcılar ve çalışan oturumda ortak evre (`FOCUS`, `BREAK`, kalan saniye) |
| `GET`, `DELETE /api/study-sessions/{id}/participants/{userId}` | Tek katılımcı; oturumdan ayrılma (yalnız kendisi). Başka oturuma katılmak da ayrılmaktır |
| `PATCH /api/interview-sessions/{id}` `{"status":...}` | `SCHEDULED` → `ROUND_1` → `ROUND_2` → `COMPLETED`; her adımı o turun mülakatçısı atar. İkinci turda roller değişir ve `questionRound2` gelir |
| `GET`, `POST /api/interview-sessions/{id}/feedback` | Tamamlanan mülakatta iki katılımcı birbirine 1-5 puan (`technical`, `communication`, `problemSolving`) ve isteğe bağlı `comment` bırakır |
| `GET`, `PUT /api/interview-sessions/{id}/feedback/{feedbackId}` | Veren ve alan okur; veren 24 saat içinde düzenler |
| `GET /api/me/history` | Tamamlanan mülakatlar, geri bildirimler, katılınan çalışma oturumları ve toplam odak süresi; oda silinse de kalır |
| `DELETE /api/me` `{"password"}` | Hesabı siler; sahip olunan odalar da silinir, kalan kayıtlarda ad "Silinmiş kullanıcı" olur. Yanlış parola 400 |

Son etkinliğinin (üye katılması, mesaj, video, oturum, geri bildirim gibi) üzerinden 30 gün geçen oda her gün 03.30'da (UTC) silinir. Tamamlanmış mülakatlar, geri bildirimler ve odak süresi geçmişte kalır.

## Gerçek zamanlı (WebSocket)

REST veri yazar, WebSocket haber verir. Tek istisna video oynatmadır: komut WebSocket ile gönderilir, durum `GET /api/rooms/{roomId}/playback` ile de okunur.

### Gerçek zamanlı kısmı gösterme

Gerekenler: `dev` profiliyle açık uygulama ([adım 3](#3-çalıştırma) ya da [Docker `dev`](#docker-ile-kurulum)), Postman'e alınmış [koleksiyon ve ortam](#giriş-ve-token), Node.js 22 ya da yenisi (`node --version`).

1. Örnek veriyi kurun: `scripts/demo-data.sh`. Sonunda "Gerçek zamanlı kısmı gösterme" başlığıyla aşağıdaki komutlar **gerçek oda ve video numaralarıyla** yazılır; onları kopyalayın. Aşağıdaki `3` ve `1`, boş bir veritabanındaki numaralardır.
2. İki terminal açıp ikisinde de depo kök dizinine geçin.
3. Terminal 1 (izleyen üye):

   ```
   node scripts/watch-room.mjs defne 3
   ```

   `DURUM` satırları çevrimiçi üyeleri ve videoyu gösterir.
4. Terminal 2 (odanın sahibi videoyu yükler):

   ```
   node scripts/watch-room.mjs mehmet 3 --load 1
   ```

   Terminal 1'de `PRESENCE_CHANGED ... mehmet ... çevrimiçi` görünür; video baştan ve duraklatılmış yüklenir (`PLAYBACK_CHANGED`; video zaten böyleyse bu satır çıkmaz).
5. Terminal 2'de Ctrl+C'ye basıp oynatmayı başlatın:

   ```
   node scripts/watch-room.mjs mehmet 3 --play
   ```

   Terminal 1'de mehmet çevrimdışı ve yeniden çevrimiçi olur, `PLAYBACK_CHANGED ... oynuyor` gelir; `KONUM` satırı 10 saniyede bir ilerler. `--pause` ve `--seek 90` de aynı biçimde denenir.
6. Postman'de tek istekle mesaj gönderin: sağ üstte **RoomMates Local** ortamı seçiliyken `00 Giriş` → `Ayşe giriş yapar` isteğine bir kez **Send** deyin. Sonra koleksiyon adına sağ tık → **Add request**; yöntem `POST`, adres `{{baseUrl}}/api/rooms/3/messages`, *Body → raw → JSON*:

   ```json
   {"content": "Merhaba!"}
   ```

   **Send** deyince iki terminalde de `MESSAGE_CREATED Ayşe: Merhaba!` satırı belirir (isteği koleksiyonun içine eklemek gerekir; token oradan gelir).
7. Ctrl+C ile iki terminali de kapatın.

Port farklıysa komutlardan önce `BASE_URL` verin: Linux / macOS / Git Bash'te `BASE_URL=http://localhost:8081 node scripts/watch-room.mjs defne 3`, PowerShell'de önce `$env:BASE_URL = 'http://localhost:8081'`. Parola örnek ya da demo parolasından farklıysa `--password` verin. Yetkisiz komutu görmek için `defne 3 --play` çalıştırın: `HATA 403`.

Kullanımı: `node scripts/watch-room.mjs <kullanıcı> <oda no> [--play | --pause | --seek <saniye> | --load <video no>]`. Video numarası `GET /api/rooms/{roomId}/videos` cevabındaki `id`'dir. İstemci bağlantı koparsa 5 saniye sonra yeniden bağlanır; reddedilirse (üye değil, yanlış parola) durur.

### Kendi istemcinizi yazarken

1. `ws://localhost:8080/ws` adresine bağlanın ve STOMP `CONNECT` gönderin: `accept-version:1.2`, `Authorization:Bearer <token>`, `heart-beat:10000,10000`. Token yalnız bu karededir. Her abonelikte `id` başlığı gerekir.
2. Sırayla abone olun: `/user/queue/errors`, `/topic/rooms/{roomId}/events`, `/app/rooms/{roomId}/state`. Önce olaylar, sonra durum: arada olan bir şey kaçmaz.

| Hedef | Yön | İçerik |
|---|---|---|
| `/topic/rooms/{roomId}/events` | abonelik (üyeler) | Odanın olayları |
| `/app/rooms/{roomId}/state` | abonelik (üyeler) | Bir kez: `{"playback", "phase", "onlineUserIds"}`; `playback` yalnız izleme odasında, `phase` yalnız çalışan oturum varsa dolu |
| `/user/queue/errors` | abonelik | Reddedilen komut: `{"status", "message"}`; bağlantı açık kalır |
| `/app/rooms/{roomId}/playback` | gönderme (sahip, moderatör) | Oynatma komutu |

Başka hiçbir hedefe izin yoktur. Olay gövdesi `{"type", "roomId", "at", "payload"}`:

| `type` | `payload` |
|---|---|
| `MESSAGE_CREATED`, `MESSAGE_UPDATED` | `{id, authorId, authorName, content, sentAt, editedAt}` |
| `MESSAGE_DELETED` | mesaj numarası (sayı) |
| `QUEUE_CHANGED` | `{videoId}`; kuyruğu REST'ten yeniden okuyun |
| `SESSION_CHANGED` | `{sessionId, kind}`; `kind` `STUDY` ya da `INTERVIEW` |
| `PHASE_CHANGED` | `{sessionId, phase: {kind, round, remainingSeconds}}` |
| `PARTICIPANTS_CHANGED` | `{sessionId, userId}` |
| `MEMBERS_CHANGED`, `MEMBER_REMOVED` | `{userId}` |
| `PRESENCE_CHANGED` | `{userId, online}`; abone kendi olayını da alır, tanımadığınız numarayı yok sayın |
| `PLAYBACK_CHANGED` | oynatma durumu (aşağıda) |
| `ROOM_DELETED` | `null`; ardından bağlantı kapanır |

| Komut (`action`) | Alanlar | Not |
|---|---|---|
| `LOAD` | `videoId`, isteğe bağlı `positionSeconds` | Videoyu duraklatılmış yükler |
| `PLAY` | isteğe bağlı `videoId`, `positionSeconds` | |
| `PAUSE` | isteğe bağlı `videoId` | Konumu sunucu hesaplar |
| `SEEK` | `positionSeconds`, isteğe bağlı `videoId` | |

`positionSeconds` 0-86400'dür. `LOAD` kuyruktaki herhangi bir videoyu alır; `PLAY`, `PAUSE` ve `SEEK`'te `videoId` verilirse yüklü video olmalıdır (değilse 409). Hiçbir şey değiştirmeyen komut olay yayınlamaz.

**Konum.** Oynatma durumu `{videoId, youtubeVideoId, playing, positionSeconds, measuredAt, serverTime}` alanlarıdır. `playing` yanlışsa konum `positionSeconds`'tır; doğruysa `positionSeconds` + (`serverTime` − `measuredAt`, en az 0) + cevabı aldığınızdan beri geçen süre.

**Bilmeniz gerekenler**
- İki istemci olayları farklı sırada görebilir. Mesajları `id`'ye, oynatma durumunu `measuredAt`'e (eskisini atın), diğer olayları `at`'e göre sıralayın.
- Bir kişiyle ilgili olarak abonelikten beri gelen olay, sonradan gelen durum cevabından üstündür; aynı kişiyle ilgili birkaç olaydan `at`'i en yeni olan geçerlidir. Olaylar neredeyse her zaman sırayla gelir ama sunucu bunu garanti etmez.
- Ayrılırken `DISCONNECT` gönderin: çevrimiçiliğiniz hemen biter; soketi siz kapatmazsanız sunucu `RECEIPT`'ten sonra kapatır.
- `ERROR` karesi olmadan kapanan bağlantı "yeniden bağlan" demektir: token'ın süresi dolmuş, bir odadan çıkarılmış ya da geride kalmış (64 KB'tan fazla bekleyen gönderim) olabilirsiniz. Yeniden bağlanmadan önce **birkaç saniye bekleyin**: sunucunun kapattığı bağlantı 15 saniye daha hem toplam hem kullanıcı sınırından sayılır. Sonra durumu yeniden okuyun.
- Sunucu dolu ise el sıkışma 503 döner; tarayıcı bunu yalnız kapanış kodu 1006 olarak görür.
- Bozuk bir kare (ya da bozuk `content-type`) bağlantıyı sonlandırır. İstemciden gelen kare en çok 8 KB'dır.
- Kalp atışı gönderin. Söz verdiği atışlar kesilen istemci, 10 saniyelik ayarla 30-40 saniye sonra düşer; atış söz vermeyen istemcinin koptuğu ancak TCP fark edince anlaşılır.
- Tarayıcıdan bağlanmak için kaynağın `CORS_ALLOWED_ORIGINS`'te olması gerekir.

## Yetki matrisi

Platform rolleri USER ve ADMIN'dir. Oda içindeki yetki oda rolüne (OWNER, MODERATOR, MEMBER) bağlıdır; odayı açan OWNER olur. Token'sız ya da geçersiz token'lı istek 401, yetkisi yetmeyen istek 403 alır.

| İşlem | Üye olmayan | MEMBER | MODERATOR | OWNER |
|---|---|---|---|---|
| Açık odayı görme, katılma | ✓ | ✓ | ✓ | ✓ |
| Özel odayı görme | 403 | ✓ | ✓ | ✓ |
| Özel odaya katılma | davet koduyla | — | — | — |
| Üye listesini görme, odadan ayrılma | 403 | ✓ | ✓ | ✓ (ayrılamaz) |
| Video listeleme, kuyruğun sonuna ekleme | 403 | ✓ | ✓ | ✓ |
| Kendi videosunu güncelleme, silme | — | ✓ | ✓ | ✓ |
| Araya video ekleme, sırayı değiştirme, başkasının videosunu güncelleme veya silme | 403 | 403 | ✓ | ✓ |
| Oynatma durumunu görme, odanın olaylarına abone olma | 403 | ✓ | ✓ | ✓ |
| Oynatma komutu gönderme | 403 | 403 | ✓ | ✓ |
| Çalışma oturumunu görme | 403 | ✓ | ✓ | ✓ |
| Çalışma oturumu oluşturma, güncelleme, başlatma, bitirme, silme (bitmiş oturum silinmez) | 403 | 403 | ✓ | ✓ |
| Katılımcıları görme, oturuma katılma, oturumdan ayrılma | 403 | ✓ | ✓ | ✓ |
| Mesaj okuma, yazma; kendi mesajını düzenleme, silme | 403 | ✓ | ✓ | ✓ |
| Başkasının mesajını silme (düzenlemeyi yalnız yazar yapar) | 403 | 403 | ✓ | ✓ |
| Mülakat oturumu oluşturma, görme | 403 | ✓ | ✓ | ✓ |
| Mülakat oturumunu güncelleme, silme (tamamlanmış oturum değişmez, silinmez) | 403 | oturumun mülakatçısı veya adayı | | |
| Mülakatta sonraki tura geçme | 403 | yalnız o turun mülakatçısı | | |
| Geri bildirim yazma, okuma, düzenleme | 403 | yalnız oturumun iki katılımcısı | | |
| Mülakatçıyı ve adayı değiştirme | 403 | yalnız o anki mülakatçı, mülakat başlamadan | | |
| Koçtan öneri isteme | 403 | yalnız o turun mülakatçısı, mülakat bitmeden | | |
| Davet kodu üretme, listeleme, iptal | 403 | 403 | ✓ | ✓ |
| Üye çıkarma (çıkarılan engellenir), engelleri listeleme ve kaldırma | 403 | 403 | ✓ | ✓ |
| Moderatör atama ve geri alma, oda ayarları | 403 | 403 | 403 | ✓ |
| Odayı silme | 403 | 403 | 403 | ✓ |

Moderatör sahibi ve başka bir moderatörü çıkaramaz. Davet kodu yalnız özel odalar için üretilir; çıkarılan kişinin o odada ürettiği kodlar iptal edilir.

**ADMIN** `/api/users` ile kullanıcıları yönetir ve devre dışı bırakır, herhangi bir odayı silebilir, yönetim actuator uçlarını görür. Oda içeriğine karışamaz: özel odaları göremez, başkasının odasında video veya oturum yönetemez. `/api/users/**` ADMIN olmayana 403 döner. Herkes kendi hesabını `/api/me` (görme, güncelleme, silme), `/api/me/password` ve `/api/me/history` ile yönetir. Etkin son ADMIN silinemez, devre dışı bırakılamaz ve rolünü bırakamaz (400).

## Mülakat koçu

Koç, `src/main/resources/knowledge` altındaki ders notlarından bir soru, beklenen maddeler ve bir devam sorusu önerir. Model yerelde [Ollama](https://ollama.com/download) ile çalışır. Ollama'yı kurup iki modeli indirin (yaklaşık 3,3 GB ve 1,2 GB); uygulama model indirmez.

```bash
ollama pull qwen3.5:4b
ollama pull bge-m3
```

Uygulama açılırken arka planda not indeksini kurar (`data/knowledge-index.json`) ve sohbet modelini belleğe yükler. Kullanım:

```
POST /api/interview-sessions/{id}/coach-suggestions
{ "level": "INTERMEDIATE", "focus": "isteğe bağlı, en çok 300 karakter" }
```

- `level`: `BEGINNER`, `INTERMEDIATE` veya `ADVANCED`.
- Konu, oturumun `topic` alanıdır ve notlarda bulunmalıdır; yoksa 400 döner.
- Kullanıcı başına günde (UTC) 20 öneri alınabilir; sonrası 429.
- Ollama kapalıysa veya modeller yoksa koç 503 döner; uygulamanın geri kalanı çalışır.

Ölçüm 6 GB'lık bir RTX 4050 ekran kartında yapıldı; yavaş makinede istek 60 saniyelik sınıra takılıp 503 dönebilir.

## Testleri çalıştırma

Windows PowerShell'de `./mvnw` yerine `.\mvnw.cmd` yazın.

Birim testleri (veritabanı istemez):

```bash
./mvnw test
```

Entegrasyon testleriyle birlikte, Docker varsa (MySQL konteyneri kendiliğinden açılır):

```bash
./mvnw verify
```

Docker yoksa testler, şema açıp silebilen bir MySQL kullanıcısıyla çalışan sunucuya bağlanır. Testler rastgele adlı `rm_test_...` şemaları açıp siler; `roommates` veritabanına dokunmaz. `roommates` kullanıcısına bu yetkiyi vermek için root olarak bir kez şunu çalıştırın: ``GRANT ALL PRIVILEGES ON `rm\_test\_%`.* TO 'roommates'@'localhost';``

Linux / macOS / Git Bash:

```bash
TEST_DB_URL=jdbc:mysql://localhost:3306 TEST_DB_USERNAME=roommates TEST_DB_PASSWORD='seçtiğiniz-parola' ./mvnw verify
```

Windows PowerShell:

```powershell
$env:TEST_DB_URL = 'jdbc:mysql://localhost:3306'
$env:TEST_DB_USERNAME = 'roommates'
$env:TEST_DB_PASSWORD = 'seçtiğiniz-parola'
.\mvnw.cmd verify
```

`TEST_DB_URL` veritabanı adı içermez. Testler Ollama istemez.

Yük testleri (`perf/`) ve SRS §6.2 performans gereksinimlerinin ölçülmüş sonuçları: [docs/performans.md](docs/performans.md).

## Canlı ortam profili

Docker Compose uygulamayı bu profille açar ([Docker ile kurulum](#docker-ile-kurulum)). `SPRING_PROFILES_ACTIVE=prod` ile:

- `DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `JWT_SECRET` zorunludur; eksik olan açılışta adıyla bildirilir.
- Örnek kullanıcı, Swagger ve OpenAPI yoktur; loglar satır başına bir JSON nesnesidir.
- İlk yöneticiyi `SEED_ADMIN_PASSWORD` oluşturur. Onu ilk açılıştan **önce** verin: yoksa `admin` adıyla herkes kaydolabilir; o hesap yönetici olmaz, yönetici de artık bu adla kurulmaz (açılışta uyarı yazılır).
- **Boş bir veritabanıyla başlayın.** `dev` profilinde açılmış hesaplar (parolaları yukarıda yazılı) veritabanında kalır; `prod` onları silmez.
- `dev` ve `prod` birlikte verilemez.

Docker'sız çalıştırmak için değişkenleri ortama verdikten sonra (Linux / macOS / Git Bash):

```bash
./mvnw -q -DskipTests package
SPRING_PROFILES_ACTIVE=prod java -jar target/roommates-0.1.0.jar
```

Windows PowerShell:

```powershell
.\mvnw.cmd -q -DskipTests package
$env:SPRING_PROFILES_ACTIVE = 'prod'
java -jar target\roommates-0.1.0.jar
```

Koçun indeksi çalışma dizinindeki `data/` klasörüne yazılır. `/actuator/health/readiness` veritabanını denetlemez; veritabanı dahil durum için `/actuator/health` kullanın.

## Vize sürümünden yükseltme

Vize sürümünün dolu veritabanı açılışta Flyway ile yeni şemaya taşınır; önce yedek alın. Eski `IN_PROGRESS` mülakatlar `ROUND_1` olur; her odanın son etkinlik zamanı taşınma anıdır, 30 günlük süre o andan sayılır. Hesaplar silinmez: `editor`, `viewer` ve eski örnek hesaplar bilinen parolalarıyla kalır ve USER olur. İkiden fazla üyesi olan eski mülakat odaları yeni üye almaz. Odaların kapanış zamanı alanı kaldırılır.

## Bilinen sınırlar

- **Mülakat koçu** ([ölçüm](docs/koc-degerlendirme.md)): 36 görülmemiş konuluk testte notlardaki 24 konunun 18'ini buldu, notlarda olmayan 12 konunun 10'unu reddetti; beklenen maddelerin yalnız dörtte üçü ile beşte dördü soruyu cevaplamaya yardım etti; 12 enjeksiyon denemesinin 2'sinde kullanıcının yazdığı yanlış bilgi soruya girdi. Öneri bir taslaktır; sormadan önce notlardan doğrulayın.
- Aday, aynı konuyla rolleri değiştirilmiş yeni bir oturum açıp benzer bir öneri alabilir.
- İki tur aynı konu ve kategoriyi paylaşır: ikinci turun adayı, birinci turda mülakatçıyken koçun önerilerini görmüş olabilir.
- Elle yeniden yazılmış birinci soru, ikinci tur sorusu seçilirken aynı soru sayılmaz.
- Çalışan bir çalışma oturumu silinirse o oturumun odak süresi geçmişten kaybolur.
- Gerçek zamanlı kısım tek sunucu içindir: aracı ve çevrimiçi listesi bellektedir; yeniden başlatınca istemciler yeniden bağlanır. Oynatma durumu veritabanındadır, kaybolmaz.
- Abone olma ve abonelikten çıkma için hız sınırı yoktur: bir üye odayı çevrimiçilik olaylarıyla doldurabilir; sahip o üyeyi çıkarabilir.
- Bağlantı sınırları geneldir, adres başına değil: art arda gelen çok sayıda reddedilen bağlantı (ör. geçersiz token ya da 10 bağlantı sınırındayken yeniden deneyip duran bir üye) yeni gelenleri 15 saniyeye kadar dışarıda bırakabilir; açık bağlantılar kalır. Çaresi ters vekilde adres başına sınırdır (bu projenin dışında).
- Çıkış (logout) ucu yoktur; parola değişse de eski token süresi dolana kadar (en çok 60 dakika) geçerlidir. Devre dışı hesabın token'ı hemen reddedilir.
- Giriş ve kayıt denemelerine hız sınırı yoktur: parola deneme sınırlanmaz. Aynı anda en çok işlemci sayısı kadar parola özeti hesaplandığı için çok sayıda eşzamanlı giriş sunucuyu düşürmez, ama o sırada girişler ve bekleyen öteki istekler saniyelerce gecikebilir.
- İstek gövdesi en çok 1 MB (fazlası 413), gövdedeki bir metin en çok 20.000 karakterdir (fazlası 400).
- Devre dışı bırakılan hesap, çalışan bir çalışma oturumunda ayrılana ya da oturum bitene kadar katılımcı görünür ve süresi sayılır.
- Mülakat tamamlandıktan sonra odadan ayrılan veya çıkarılan kişi geri bildirim bırakamaz.
- E-posta doğrulaması ve parola sıfırlama yoktur: unutulan parolayı yalnız ADMIN değiştirebilir.
- PATCH ile alan boşaltılamaz (`null` "gönderilmedi" demektir); bunun için PUT kullanılır. PATCH gövdesinde `id` 400 döner.

## Sık hatalar

| Belirti | Sebep ve çözüm |
|---|---|
| `Could not resolve placeholder 'JWT_SECRET'` | `JWT_SECRET` tanımlı değil; `.env.local` ya da ortam değişkeni |
| `JWT_SECRET en az 32 bayt olmalı` | Anahtar kısa; `openssl rand -base64 48` ile üretin |
| `Access denied for user 'roommates'@'localhost'` | `DB_PASSWORD` yanlış veya boş |
| `Communications link failure` | MySQL çalışmıyor ya da `DB_URL`'deki port yanlış |
| `Unknown database 'roommates'` | 1. adımdaki SQL betiği çalıştırılmamış |
| `Port 8080 was already in use` | Uygulama zaten açık; kapatın ya da `SERVER_PORT` verin |
| Her istekte 401 | Token yok, süresi dolmuş ya da `JWT_SECRET` değişmiş; yeniden giriş yapın. `pasif` hesabı giremez |
| Swagger 404 veriyor | Uygulama `dev` profilinde açılmamış |
| `.env.local` değerleri okunmuyor ya da sonunda görünmez karakter var | IDE dosyayı okumaz; betikler Windows satır sonunu (CRLF) temizler, başka araç için LF ile kaydedin |
| Koç 503 dönüyor | Ollama kapalı, model indirilmemiş ya da yavaş |
| `required variable ... is missing a value` | Docker: `.env` yok ya da adı geçen değişken boş |
| Docker derlemesi `UnknownHostException: repo.maven.apache.org` ile duruyor | Konteynerler bu ağın DNS sunucusuna erişemiyor. Linux'ta imajı `docker build --network=host -t roommates-app .` ile derleyin, sonra `--build` olmadan açın: `docker compose up -d` (`dev` için `docker compose -f compose.yaml -f compose.dev.yaml up -d`) |
| Docker'da `app` sürekli yeniden başlıyor, günlükte `Access denied for user` | Veritabanı parolaları ilk açılışta yazılır. Eski `DB_PASSWORD`'e dönün ya da `docker compose down -v` ile (veriler silinir) baştan kurun |
| Docker'da `app` sürekli yeniden başlıyor, günlükte `is not allowed to connect to this MySQL server` ya da `Detected failed migration` | İlk kurulum yarıda kesilmiş (ör. bilgisayar kapanmış). Veri henüz yoksa `docker compose down -v` ile silip yeniden açın |
| Docker'da `port is already allocated` ya da `address already in use` | `.env`'de `APP_PORT` ile başka port verin |
