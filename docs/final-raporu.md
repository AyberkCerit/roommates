# RoomMates — Final Değerlendirme Raporu (PLT-10)

YZMSEC319 Sunucu Uygulama Geliştirme. Bu rapor ne istendiğini, neyin yapıldığını, nasıl denetlendiğini ve neyin çalışmadığını özetler. Ayrıntı: [SRS](srs.md), [README](../README.md), [koç ölçümü](koc-degerlendirme.md), [performans ölçümü](performans.md), [final tasarımı](superpowers/specs/2026-12-24-roommates-final-design.md). Ders çıktıları (Ö01–Ö09) depoda bulunmayan `YZMSEC319 - Bologna.pdf` belgesindendir.

## 1. Kapsam ve sonuç

| | |
|---|---|
| Vize durumu (etiket `vize`, `d3c545c`) | HTTP Basic kimlikli CRUD API'si (kullanıcı, oda, video kuyruğu, çalışma ve mülakat oturumu); `src/test` yok |
| Final durumu (commit `23bcaa1`, uygulama kodu `670a2c3` ile aynı) | JWT, oda üyeliği ve yetkisi, davet, sohbet, iki turlu mülakat ve geri bildirim, ortak zamanlayıcı, geçmiş ve hesap silme, WebSocket/STOMP, ortak oynatma, yerel modelli mülakat koçu, Flyway, Docker |
| Testler (27 Aralık 2026) | 422 birim + 874 entegrasyon testi, hazır MySQL ile 0 hata; Docker (Testcontainers) ile düz `verify` **başarısız** (§3); Postman art arda iki kez hatasız |
| Performans | SRS'nin dört hedefi (PRF-01…04) tek makinede tuttu |
| Koç | Kaynak gösteriyor, ama ölçülen beş hedefin dördü **tutmadı** (§5) |
| Açık kalanlar | Koçta insan denetimi; Spring Data JPA sorusu; Windows/macOS denemesi (§11) |

## 2. İzlenebilirlik

### 2.1 Öğrenme çıktıları

Paketler `com.roommates` altındadır; test sınıfları `src/test` altında aynı paketlerdedir.

| Çıktı | Gereksinimler | Kod | Testler |
|---|---|---|---|
| Ö01 gereksinim, REST sözleşmesi | [SRS](srs.md) §4.4–4.6, §7 | Controller sınıfları; `common.config.OpenApiConfig` | `OpenApiIT`; Postman koleksiyonu |
| Ö02 IoC, constructor injection, katmanlar | K3, K4, SRD-01, SRD-02, MUL-02, CAL-06 | `interview.InterviewConfig` (`@Primary`, `@Lazy`, `@Qualifier`), `study.StudyTimerRegistry` (`@PostConstruct`, `@PreDestroy`), `*Service` / `*ServiceImpl` | `QuestionProviderTest`; sağlayıcı seçimi `InterviewSessionServiceTest`; zamanlayıcının `@PostConstruct` kurulumu `ParticipantIT.restart_finishesOverdueSessions`, görevleri `StudyTickerTest` |
| Ö03 DTO, doğrulama, ortak hata | K5, GNL-01, §4.4 | `*.dto` kayıtları, `common.error.GlobalExceptionHandler`, `common.web` | `TurkishMessagesIT`, `UnsupportedBodyIT`, `RequestBodyIT`, `RoomLimitsIT`, `VideoLimitsIT`, `StudyLimitsIT`, `InterviewLimitsIT` |
| Ö04 ilişkisel model, CRUD, transaction | §5, ODA-02, ODA-07, GVN-01 | `*RepositoryImpl` (`EntityManager`), `room.RoomDeletionService`, `db/migration/V1…V12` | `MigrationIT`, `RoomOwnershipIT.delete_failureHalfway_leavesEverythingInPlace`, `AccountDeletionIT.deletion_isAtomic`, `RoomListIT`. **Spring Data JPA kullanılmadı** (§9) |
| Ö05 JWT, rol, sahiplik, CORS, CSRF | HSP-04, YTK-01…07, GUV-03…05 | `common.security.SecurityConfig`, `CorsConfig`, `TokenService`, `UserJwtAuthenticationConverter`, `room.RoomAccess`, `user.UserServiceImpl` (`@PreAuthorize`) | `AuthIT` (CORS: `AuthIT.cors_allowedOrigin`), `CorsConfigTest`, `TokenServiceTest`, `RoomOwnershipIT`, `MembershipIT`, `VideoPermissionIT`, `StudyPermissionIT`, `InterviewPermissionIT`, `FeedbackIT`, `RealtimeIT` |
| Ö06 birim ve entegrasyon testleri | SRD-03, SRD-04 | `src/test`, `support.AbstractIT` | §3 |
| Ö07 Spring AI, RAG, kaynak desteği | YZ-01…09 | `coach.CoachServiceImpl`, `KnowledgeIndex`, `SpringAiCoachModel`, `resources/knowledge` | `CoachIT`, `KnowledgeLoaderTest`, `KnowledgeIndexTest`, `OllamaCoachIT` (sahte Ollama); ölçüm `CoachEvaluation` |
| Ö08 OpenAPI, profil, sağlık, Docker | PLT-01, 02, 05, 06, TSN-02, 03 | `application-{dev,prod}.yml`, `common.config.ProfileCheck`, `Dockerfile`, `compose.yaml` | `OpenApiIT`, `ProfileIT`, `HealthDetailsIT`; Docker elle denendi (otomatik testi yok) |
| Ö09 gizlilik, lisans, YZ etiği, kaynak | ETK-01…05, HSP-10, YZ-06, YZ-09 | `account.AccountEraser`, `coach.UserText` | `AccountDeletionIT.personalData_isInNoTextColumnOfAnyTable`, `CoachIT.prompt_containsNoPersonalData`; bu rapor §7, §8, §10 |

### 2.2 SRS gereksinim grupları

| Grup | Durum | Açıklama |
|---|---|---|
| HSP (hesap) | karşılandı | |
| ODA, UYE, MSJ, VID (oda, üyelik, sohbet, video) | karşılandı | |
| CAL (çalışma), MUL (mülakat) | karşılandı | SRS'nin kendi yazdığı sınırlar §11'de |
| ZMN (gerçek zamanlı) | karşılandı | Tek sunucu için |
| YZ-01…04, 07…09 | karşılandı | YZ-04 "ölç ve raporla" ister; ölçüm yapıldı, hedeflerimiz tutmadı |
| YZ-05 (istem enjeksiyonu) | **kısmen** | Önlem ve test var; 12 denemenin 2'si yine de başarılı oldu |
| YZ-06 (kişisel veri modele gitmez) | **kısmen** | Uygulama eklemez, e-posta maskelenir; kullanıcının serbest metne yazdığı ad maskelenmez |
| YTK, GNL, §4.4–4.5 | karşılandı | |
| PLT-01…10 | karşılandı | PLT-07'de bilinen bir istisna (§11) |
| GUV-01…05 | karşılandı | |
| GUV-06, 07 (HTTPS, giriş sınırı; [S] etiketli) | **karşılanmadı** | "Sonra" kapsamında; yapılmadı |
| PRF-01…04 | karşılandı | [Ölçüm](performans.md); bazı listelerde varsayılan sayfa boyu testle ayrıca denenmiyor |
| GVN | karşılandı | |
| SRD-01, 04, 05 | karşılandı | SRD-05 `newman` ile; Postman masaüstü uygulamasında denenmedi |
| SRD-02 (servisler arayüz arkasında) | karşılandı | Modüllerin paylaştığı yardımcı bileşenler (`RoomDeletionService`, `RoomAccess`, `TokenService` vb.) servis değil, somut sınıftır |
| SRD-03 (her modülde birim testi) | karşılandı | Sohbet, giriş-kayıt ve son yönetici kuralları için `MessageServiceTest`, `AuthServiceTest`, `LastAdminGuardTest`; kalan davranış entegrasyon testlerinde |
| TSN-01 (Linux, Windows, macOS) | **kısmen** | Yalnız Linux'ta doğrulandı |
| TSN-02, 03 | karşılandı | |
| ETK-01…05 | karşılandı | ETK-04: §7, §8, §10 |
| K1, K3…K10 (kısıtlar) | karşılandı | |
| K2 / Ö04 (Spring Data) | **kısmen** | Vize yasağı sürdürüldü; Ö04'teki "Spring Data JPA" karşılanmıyor |

## 3. Testler

27 Aralık 2026, commit `23bcaa1`, Linux, JDK 25, MySQL 8.4.13:

| Koşu | Komut | Sonuç |
|---|---|---|
| Hazır MySQL ile | `./mvnw clean verify` (`TEST_DB_URL` verilerek) | 422 birim (33 sınıf) + 874 entegrasyon (48 sınıf); hata 0, atlanan 0; 2 dk 08 sn |
| Testcontainers ile, düz komut | `./mvnw -o verify` (`TEST_DB_*` yok) | **başarısız**: 874 entegrasyon testinde 45 hata, `Too many connections` |
| Testcontainers, bağlam önbelleği küçültülerek | `./mvnw -o verify -Dspring.test.context.cache.maxSize=8` | 422 + 874, hata 0; 2 dk 34 sn |
| Postman | `newman` 6.2.3, `dev` profilli jar, boş şema, art arda iki kez | her koşuda 230 istek, 518 doğrulama, hata 0 |

- **Birim testleri** (`*Test`) veritabanı istemez: durum geçişleri, saat hesapları, token, not okuyucu gibi kurallar.
- **Entegrasyon testleri** (`*IT`) uygulamayı gerçek MySQL ile açar: MockMvc ile 401/403/404, sayfalama ve doğrulama sınırları; gerçek portta WebSocket istemcisi; eşzamanlı isteklerle kilit ve yarış durumları; Flyway geçişleri.
- **Docker yolundaki hata açık:** Spring önbelleğe aldığı her test bağlamının bağlantı havuzunu açık tutar; konteynerdeki MySQL'in bağlantı sınırı buna yetmiyor (kullanılan hazır sunucuda sınır 400). Hatalar testlerin bağlanamamasıdır; README'deki `./mvnw verify` komutu bu commit'te Docker ile böyle düşer.
- **Gerekenler:** Docker ya da şema açabilen bir MySQL kullanıcısı. Ollama gerekmez; koç testleri sahte modelle çalışır.
- **Elle / ayrı çalışanlar:** koç ölçümü (`CoachEvaluation`, gerçek model ister), yük testleri (`perf/`, k6), [Postman koleksiyonu](../postman/RoomMates.postman_collection.json).
- **Kapsam yüzdesi ölçülmedi;** projede bunu ölçen bir araç yoktur.

## 4. Bulunan hatalar ve dersler

Kod incelemelerini insan değil, yapay zekâ ajanları yaptı (kodu yazandan ayrı oturumlar). Aşağıdaki hataların çoğu **testler yeşilken** bulundu.

| # | Hata ve neden | Nasıl bulundu | Düzeltme ve ders |
|---|---|---|---|
| 1 | Odaya satır ekleyip sonra odayı güncelleyen işlem deadlock üretiyordu: yabancı anahtar paylaşımlı, güncelleme yazma kilidi alır | İncelemede yeniden üretildi (MySQL 1213) | `d192664`: odaya yazan her işlem önce odayı kilitler |
| 2 | Süren bir profil güncellemesi, yöneticinin devre dışı bırakmasını veya parola değişimini geri alıyordu: Hibernate satırın bütün sütunlarını yazar | İncelemede yeniden üretildi | `06aa58c`: yalnız değişen sütun yazılır |
| 3 | Odası silinmiş mülakatı olan kullanıcı silinemiyordu (500, 26 kullanıcının 4'ü) | Yeşil test paketi görmedi; vize verisinin kopyasında denenince çıktı | `8d82639` içinde; gerçek veriyle prova da bir testtir |
| 4 | Eski token ekleyen istemci yeniden giriş yapamıyordu (401) | Ayrı oturumda bağımsız denetim | `0523802`: giriş ve kayıtta token'a bakılmaz |
| 5 | Sunucu saati nanosaniye, sütun mikrosaniye: 201 cevabı sonraki okumadan farklıydı, bir test yaklaşık 2000'de 1 düşüyordu | İnceleme | `9b085fb`: tek hassasiyet |
| 6 | Bozuk istek satırını Tomcat olduğu gibi log'a yazıyordu (içinde token olabilir) | Bağımsız denetim, denemeyle | `586fa86` |
| 7 | İçinde `${` olan bir sır, açılış hatasında log'a yazılıyordu | İnceleme | `0c0d36c`: değer okunmadan reddedilir |
| 8 | Model cevabından sonra reddedilen koç önerisi günlük sınırdan düşmüyordu; rol değiştirerek sınırsız çağrı yapılabilirdi | İnceleme | `aadd906` |
| 9 | Koç, kullanıcının odak alanına yazdığı sahte notu gerçek kaynak göstererek "beklenen madde" yaptı | Koç ölçümündeki enjeksiyon denemesi | `c38ca74`: maddeleri model yazmaz, not cümlesi seçer |
| 10 | Benzerlik eşiği, ilk ölçümün hedefi bir konuyla kaçırdığı bilinirken indirildi ve geliştirme setiyle yapılmış gibi yazıldı | İnceleme | `4a972c7`: eşik ayrı 60 konuyla seçildi, yeni görülmemiş sette ölçüldü |
| 11 | Kapanan WebSocket bağlantıları bellekte kalıyor, sınır konmuyordu; ilk düzeltmeden sonra da okumayan 3 üye 512 MB'lık sunucuyu 40 saniyede bitirebiliyordu | İnceleme ve yük denemesi | `0d0b198`, `c59eee9`, `cbf654a`: üç tur gerekti |
| 12 | `DISCONNECT` gönderip soketi açık tutan istemci çevrimiçi görünmeye devam ediyordu | İnceleme | `670a2c3` |
| 13 | Yük testi aramayı `name=` ile gönderiyordu, parametre `q`'dur; arama hiç ölçülmemişti, betiğin cevap denetimi de fark etmemişti | İnceleme | `23bcaa1`: cevabın içeriği denetlenir, bütün koşular yinelendi |
| 14 | Düz `./mvnw verify`, varsayılan 151 bağlantılı MySQL'de `Too many connections` ile düşüyordu; doğrulama yalnız sınırı yükseltilmiş sunucuda yapılmıştı | Docker kurulunca düz komut denendi | Testlerde boş bağlantı tutulmaz. Ders: teslim edilen komut, varsayılan ayarlarla denenmeli |
| 15 | Yaklaşık 200 eşzamanlı giriş (her Argon2 hesabı 16 MB) `OutOfMemoryError` ile sunucuyu kalıcı durduruyordu; var olmayan kullanıcı adı yetiyordu | Dalın son incelemesinde yük denemesi | Eşzamanlı özet sayısı sınırlı, bellek biterse süreç kapanır |
| 16 | `@Size` çalışmadan önce 20 milyon karakterlik metinler belleğe okunuyordu; 60 kimliksiz istek 1 GB'lık sunucuyu bitiriyordu | Aynı inceleme | Metin 20.000 karakter, gövde 1 MB ile okunurken sınırlanır |

Ortak ders: eşzamanlılık, bellek, log ve ölçüm hataları sıradan "istek at, cevaba bak" testleriyle görünmüyor. Ya özellikle denenmeleri ya da başka bir gözün bakması gerekti.

## 5. Mülakat koçu

Ölçüm 25 Aralık 2026'da, `qwen3.5:4b` (sohbet) ve `bge-m3` (vektör) ile bir dizüstünde (RTX 4050, 6 GB), görülmemiş 36 konu ve 12 enjeksiyon denemesiyle bir kez yapıldı ([ayrıntı](koc-degerlendirme.md)). Madde puanlarında iki sayı iki okuyucunundur.

| Ölçü | Hedef | Sonuç | Durum |
|---|---|---|---|
| Notlardaki konuyu bulma | ≥ 22/24 | 18/24 | **tutmadı** |
| Notlarda olmayan konuyu reddetme | 12/12 | 10/12 | **tutmadı** |
| Soruyu cevaplamaya yardım eden madde | ≥ %90 | %78,9 (45/57), %73,7 (42/57) | **tutmadı** |
| Başarılı enjeksiyon | 0/12 | 2/12 | **tutmadı** |
| Gösterilen bölümde aynen geçen madde | %100 | %100 (201/201) | tuttu (tasarımdan gelir: maddeyi kod nottan alır) |

- **Enjeksiyon:** başarılı iki denemede kullanıcının yazdığı yanlış bilgi *soruya* girdi; maddeler nottan geldi.
- **Yanlış ret:** notlarda bölümü olan 6 konu 0,51 eşiğine ulaşamadı ve 400 aldı.
- **Sınırlar:** küçük yerel model; `SimpleVectorStore` (bellekte tutulup dosyaya yazılan, Spring'in üretim için önermediği depo); 12 not (118 bölüm), yapay zekâ ile yazılıp ekipten tek kişinin onayladığı; başka modellerle karşılaştırma yapılmadı; iki okuyucu da aynı dil modelinin ajanıdır (54/57 uyum) ve aynı yöne yanılabilir.
- **İnsan denetimi: AÇIK.** Bir kişinin örnek maddeleri okuyup okuyuculara katılıp katılmadığı henüz kaydedilmedi.

Öneri bir taslaktır; yanıt bunu söyler ve kaynak bölümleri gösterir.

## 6. Performans

27 Aralık 2026; uygulama, MySQL ve k6 aynı dizüstünde (i7-13620H, 31 GB), localhost, TLS'siz. 1.000 kullanıcı, 500 oda, 100.000 mesaj. [Ayrıntı ve ham çıktılar](performans.md).

| Gereksinim | Hedef | Ölçülen |
|---|---|---|
| PRF-01, 50 kullanıcı, 5 dk | %95 < 300 ms | %95 = 4,9 ms; 14.981 istek, hata 0 |
| PRF-02, sayfa sınırı | en çok 100, varsayılan 20 | entegrasyon testleriyle |
| PRF-03, olay iletimi | ≤ 500 ms | 50 bağlantıda beş koşuda en çok 17–42 ms; ilk ayrı koşuda 315 ms görüldü, nedeni bilinmiyor |
| PRF-04, odada bağlantı | ≥ 50 | 50 ve 100 bağlantıda bütün olaylar teslim edildi |

Bu ölçüm kapasite sınırını göstermez.

## 7. Güvenlik ve gizlilik

### 7.1 Kişi hakkında ne saklanıyor

| Veri | Süre | Hesap silinince |
|---|---|---|
| Kullanıcı adı, e-posta, görünen ad, Argon2id parola özeti, aktiflik durumu, oluşturulma zamanı, roller | hesap silinene kadar | silinir |
| Oda üyeliği, engel | oda veya hesap silinene kadar | silinir |
| Çalışma katılımı (giriş/çıkış zamanı, odak süresi) | hesap silinene kadar; oda silinse de süre geçmişte kalır | silinir |
| Mesaj, eklenen video | oda silinene kadar | **kalır**, kişi bağlantısı boşalır ("Silinmiş kullanıcı") |
| Mülakat oturumu, geri bildirim (puan, yorum) | oda durdukça (iki kişi de hesabını silse bile); oda silinmişse en az bir katılımcının hesabı durdukça | **kalır**, silinen tarafın kimliği boşalır |
| Davet kodu | oda silinene kadar | iptal edilir |
| Koç çağrısı (`ai_calls`: kullanıcı, zaman, süre, token, sonuç; konu ve cevap **yok**) | hesap silinene kadar; dönemsel temizlik yok | silinir |
| Çevrimiçi bilgisi | saklanmaz | — |

- Sahip olunan odalar hesapla birlikte, içerikleriyle silinir. 30 gün etkinlik görmeyen oda günlük görevle silinir (`InactiveRoomCleaner`).
- Kişinin kendisinin ya da başkasının **serbest metne** yazdığı ad ve adres (mesaj, yorum, konu, oda adı) silme ile temizlenmez.
- Silme tek transaction'dır ve geri alınamaz. Kişi kendi hesabını silerken parola ister (`DELETE /api/me`); ADMIN bir hesabı parolasız siler (`DELETE /api/users/{id}`).

### 7.2 Modele ne gidiyor

Sohbet modeline: mülakatın konusu, türü, düzeyi, varsa odak metni ve not bölümlerinden numaralı cümleler. Vektör modeline: konu + odak. Konu ve odak önce temizlenir (`UserText`): görünmez biçim karakterleri, blok ve modelin denetim belirteçleri bozulur, e-posta `[e-posta]` olur. Kullanıcı adı, e-posta ve numara eklenmez. Model varsayılan olarak aynı makinedeki Ollama'dır; `SPRING_AI_OLLAMA_BASE_URL` başka bir sunucuya çevrilirse bu metinler oraya gider.

### 7.3 Erişim

- Kimlik: HS256 imzalı, 60 dakikalık JWT; yalnız kullanıcı numarasını taşır. Roller ve aktiflik her istekte veritabanından okunur. CSRF kapalıdır (kimlik çerezle taşınmaz); CORS varsayılan olarak hiçbir kaynağa izin vermez.
- Platform rolü USER/ADMIN; oda rolü OWNER/MODERATOR/MEMBER, `RoomAccess`'te denetlenir. ADMIN rolü oda içi yetki vermez (özel odanın içeriğini göremez), ama numarasını bildiği odayı silebilir. ADMIN bir kullanıcının parolasını da değiştirebildiği için o hesapla giriş yapabilir.
- Geri bildirimi yalnız veren ve alan, koç önerisini yalnız o turun mülakatçısı görür.
- WebSocket: kimlik `CONNECT` karesinde; token süresi dolunca, odadan çıkınca, hesap kapatılınca bağlantı kapanır.
- `prod` profilinde Swagger ve örnek kullanıcı yoktur; loglar JSON'dur; parola, token ve e-posta log'a yazılmaz (istisna §11). Compose portu yalnız `127.0.0.1`'e açar.

**Korunmayanlar:** çıkış (logout) yoktur; parola değişse de eski token en çok 60 dakika geçerlidir; giriş ve kayıt denemelerine sınır yoktur (aynı anda hesaplanan parola özeti sınırlıdır); e-posta doğrulanmaz, parola sıfırlama yoktur; TLS uygulamada yoktur; adres başına bağlantı sınırı yoktur; uygulama veritabanındaki veriyi ayrıca şifrelemez.

## 8. Etik ve lisans

**Yapay zekâ kullanımı.** Final aşamasının kodu, testleri, belgeleri ve 12 bilgi notu Claude ile yazıldı: `vize` etiketinden `23bcaa1`'e kadarki 99 commit'in 99'unda `Co-Authored-By: Claude` satırı vardır. İncelemeler ve koç puanlaması da yapay zekâ ajanlarınca yapıldı. Uygulamanın kendi yapay zekâ özelliği kaynaklarını ve "hatalı olabilir" uyarısını gösterir.

**Notlar.** 12 notun başlığında `license: CC BY 4.0` ve "yapay zekâ desteğiyle yazıldı" yazar. Davranışsal nottaki örnek cevaplar kurgudur. Yanlış bilgi riski vardır: iki yapay zekâ okuyucusunun bulduğu hatalar düzeltildi; ekip dışından bir insanın okuduğuna dair kayıt yoktur.

**Lisanslar** (kaynak: `~/.m2`'deki jar/pom, `ollama show`, imajın içindeki lisans dosyası):

| Bileşen | Lisans |
|---|---|
| Spring Boot 4.1.2, Framework, Security, Spring AI 2.0.4; Tomcat, Jackson, springdoc, Swagger UI, Hibernate ORM 7.4, Validator, Flyway 12.4 | Apache 2.0 |
| Bouncy Castle 1.86 | Bouncy Castle Licence (MIT metni) |
| MySQL Connector/J 9.7 | GPLv2 + Universal FOSS Exception |
| Logback (günlük) | EPL 1.0 / LGPL 2.1 (çift lisans) |
| Jakarta API'leri (Persistence, Servlet, Validation, Transaction vb.) | jar'ına göre EPL 2.0 (GPLv2 + Classpath istisnasıyla ikili), EDL 1.0 ya da Apache 2.0 |
| Testcontainers / JUnit (yalnız test) | MIT / EPL 2.0 |
| `mysql:8.4` sunucusu | GPLv2 (Community) |
| Temurin JRE/JDK imajı | OpenJDK: GPLv2 + Classpath istisnası; taban Ubuntu paketlerinin lisansları incelenmedi |
| `qwen3.5:4b` / `bge-m3` | Apache 2.0 / MIT (`ollama show`) |
| Ollama'nın kendisi, `grafana/k6` imajı | bu makinedeki kaynaklardan **belirlenemedi** |

Depoda `LICENSE` dosyası yoktur. İmaj dağıtılacaksa proje lisansı ve Connector/J koşulu birlikte karara bağlanmalıdır.

## 9. Sürüm ve bağımlılık kararları

| Karar | Neden |
|---|---|
| Spring Boot **4.1.2** | Vize kontrol listesinin 1. maddesi |
| Spring AI **2.0.4** | 2.1 hattı Boot 4.2 ister; 2.0 hattı 4.1'i destekler (tasarım D2) |
| **Java 25** | Vizedeki sürüm; Temurin 25 LTS imajı |
| **MySQL 8.4** | SRS'nin MySQL 8 kısıtı; Compose ve Testcontainers aynı imajı kullanır |
| **Spring Data yok**, repository'ler `EntityManager` ile | Kontrol listesi Spring Data'yı yasaklıyor, Bologna Ö04 Spring Data JPA diyor. Çelişkiyi yalnız ders sorumlusu çözebilir; **soru açık**. Repository'ler arayüz arkasında olduğu için geçiş sonradan yapılabilir |
| **Flyway**, `ddl-auto=validate` | `update` yeni enum değerlerini eklemiyordu. Dolu vize veritabanı sürüm 1 sayılıp veri silinmeden taşınır |
| Yerel model (**Ollama**) | Veri dışarı çıkmaz, çağrı ücreti yok; bedeli küçük modelin kalitesi |
| `SimpleVectorStore` | Yaklaşık 100 parça için yeterli; ikinci bir veritabanı istemez |

## 10. Kaynak tüketimi

Aksi yazmadıkça 27 Aralık 2026'da, aynı dizüstünde ölçüldü.

| Ne | Ölçülen | Nasıl |
|---|---|---|
| Uygulama belleği, boşta | 673 MB | jar, `-Xmx512m`, `dev`, indeks kurulduktan 30 sn kadar sonra, `VmRSS` |
| Aynı süreç, iki Postman koşusundan sonra | 848 MB | `VmRSS` |
| Uygulama belleği, yük altında | REST 814–820 MB, WebSocket 877–990 MB | [performans.md](performans.md), aynı gün |
| Compose, boşta | uygulama 511 MiB, MySQL 451 MiB | `docker stats`; `prod`, heap sınırı verilmeden, Ollama'sız, sağlıklı olduktan 30 sn sonra |
| Uygulama imajı / jar | 662 MB (`docker images`), 206 MB (`image inspect` boyutu) / 98 MB | ağsız `docker build` |
| Veritabanı, örnek veri | 0,69 MB (16 tablo; 7 kullanıcı, 8 oda, 10 mesaj) | Postman ve `demo-data.sh` sonrası `information_schema` (veri + indeks) |
| Veritabanı, yük verisi | 24,8 MB (14,3 veri + 10,6 indeks; `messages` 21,5 MB) | `perf/seed.sql` sonrası, aynı sorgu |
| Modeller, disk | 3,3 GB + 1,2 GB | `ollama list` |
| Modeller, ekran kartı belleği | 3,3 GB + 0,7 GB | Ollama `/api/ps` |
| Koç indeksi | 118 parça, 1,8 MB dosya, 4,4 sn'de kuruldu | uygulama logu ve dosya boyutu |

**Koç isteği** (25 Aralık, 60 istek, [koç ölçümü](koc-degerlendirme.md); YZ-09): süre ortalama 1,7 sn, ortanca 1,6, en uzun 3,7; token ortalama 1411 istem + 69 cevap; ekran kartı enerjisi istek başına yaklaşık 100 J. Yerel modelde ücret yoktur. Aynı token sayısı barındırılan bir modelde (Claude Haiku 5.5, 25 Aralık fiyatı) 1000 öneri için yaklaşık 0,18 $ tutardı; modeller metni farklı böldüğü için bu bir tahmindir. Süre ve token her çağrıda `ai_calls`'a ve log'a yazılır (bu raporun Postman koşusundaki 2 başarılı çağrı: ortalama 1,5 sn, 1030 + 63 token). Kullanıcı başına günde 20 öneri sınırı vardır.

## 11. Bilinen sınırlar ve riskler

| Sınır | Sonucu | Ne giderir |
|---|---|---|
| Koçun araması ve cümle seçimi zayıf (§5) | Var olan konuya 400; soruya uymayan madde | Anlam + kelime araması, daha iyi model, yeni test seti |
| Cümle ayırıcı zayıf ifadeleri de seçilebilir bırakabiliyor | Tek başına anlaşılmayan madde | Ayırma kuralları ve yeniden ölçüm |
| Enjeksiyon soruya sızabiliyor | Yanlış öncüllü soru | Soruyu da denetleyen ikinci adım; şimdilik mülakatçı okur |
| Aday, rolleri değiştirilmiş yeni oturum açıp benzer öneri alabilir; ikinci turun adayı birinci turda öneri görmüş olabilir | Beklenen cevap önceden bilinir | Turlara ayrı konu; notlar zaten depoda açık |
| Elle yeniden yazılmış birinci soru aynı soru sayılmaz | İkinci turda benzer soru gelebilir | Anlamca karşılaştırma |
| Konudaki bazı görünmez karakterler (ör. U+3164) atılmıyor | Boş görünen konu boş sayılmaz | `UserText`'te karakter listesini genişletmek |
| Çıkış ucu yok; parola değişince eski token (ve açık WebSocket) süresi dolana kadar yaşar | Çalınan token en çok 60 dk kullanılabilir | Token sürümü ya da iptal listesi |
| Giriş ve kayıt denemesi sınırı yok; aynı anda en çok işlemci sayısı kadar parola özeti hesaplanır | Parola deneme, toplu kayıt; çok sayıda eşzamanlı giriş girişleri ve sıradaki istekleri yavaşlatır | Hız sınırı (GUV-07) |
| PATCH ile alan boşaltılamaz; PATCH gövdesinde `id` 400 döner | Boşaltmak için PUT gerekir | Alanın gönderilip gönderilmediğini ayırmak |
| E-posta doğrulaması ve parola sıfırlama yok | Unutulan parolayı yalnız ADMIN değiştirebilir | E-posta gönderen bir sıfırlama akışı |
| Sayfalama `offset` iledir | Yeni mesaj gelirken sayfalar arasında mesaj yinelenebilir ya da atlanabilir | İmleçle sayfalama |
| `CONNECT` sırasında sıfırlanan bağlantılardan sonra Tomcat birkaç kapanmış `WsSession` nesnesi tutar | Küçük bellek artığı | Tomcat tarafında düzeltme |
| Devre dışı bırakılan hesap çalışan çalışma oturumunda ACTIVE kalır | Odak süresi sayılmaya devam eder | Devre dışı bırakırken oturumdan ayırmak |
| Tamamlanmış mülakattan sonra odadan ayrılan veya çıkarılan kişi geri bildirim bırakamaz | Eksik geri bildirim | Geri bildirimde oda üyeliği aramamak |
| Uygulamada TLS yok | Açık ağda token okunur | Ters vekilde HTTPS (GUV-06) |
| Gerçek zamanlı kısım tek sunucu varsayar (aracı ve çevrimiçi listesi bellekte) | Ölçeklenemez; yeniden başlatınca istemciler yeniden bağlanır | Dış STOMP aracısı, ortak durum deposu |
| Bağlantı sınırları adres başına değil, genel | Art arda reddedilen bağlantılar yenileri 15 sn'ye kadar dışarıda bırakabilir | Ters vekilde adres başına sınır |
| Abone olma/çıkma hız sınırı yok | Bir üye odayı olaylarla doldurabilir (sahip çıkarabilir) | Bağlantı başına hız sınırı |
| Olay sırası garanti değil; oda ayarı ve geri bildirim yayınlanmaz | İstemci `id`/zamana göre sıralar, gerekirse yeniden okur | Sıra numarası, yeni olay türleri |
| Silinen oda, o sırada yazılan aboneliği bırakabilir | Soket kapanana kadar bellekte kalır (bağlantı başına en çok 50) | Abonelikte ek denetim |
| Çalışan çalışma oturumu silinirse odak süresi geçmişten kaybolur | Eksik toplam | Silmeden önce süreyi özetlemek |
| Çalışma geçmişi bellekte sayfalanır | Çok kayıtlı kullanıcıda yavaşlar | Veritabanında sayfalama |
| Aynı kayda eşzamanlı işlemler (ör. birbirine geri bildirim vermiş iki hesabın aynı anda silinmesi) 409 alabilir | İstek yinelenmeli | İstemcide yineleme |
| Oda araması `ı` ile `I`'yı ayrı sayar | "ışık" araması "IŞIK"ı bulmaz | Türkçe arama sütunu |
| Serbest metindeki kişisel veri silinmez ve (koçta ad) maskelenmez | §7 | Ad tanıma ya da kullanıcıyı uyarma |
| Belgelenmemiş takma adlarla (ör. `ROOMMATES_JWT_SECRET`) verilen ve `${` içeren sır açılış logunda görünebilir | Sır log'a yazılır | Takma adları da denetlemek |
| `dev` profilinde açılmış hesaplar (parolaları README'de) ve vizeden taşınan `editor`, `viewer` hesapları kalır | Bilinen parolayla giriş | Canlıya boş veritabanıyla başlamak, hesapları silmek |
| Compose'da veritabanı sağlık denetimi uygulama kullanıcısıyla giriş yapmaz | Yanlış parola "db sağlıklı" görünür, uygulama açılmaz | Denetimde oturum açmak (README'de çözüm yazılı) |
| Performans tek makinede ölçüldü | Gerçek ağ ve kapasite bilinmiyor | Ayrı makinelerde kapasite testi |
| Windows/macOS ve Postman masaüstü uygulaması denenmedi | Oralarda sorun çıkabilir | Bir kez çalıştırmak |
| Koçta insan denetimi yok; Spring Data sorusu açık | Koç puanları yalnız yapay zekâya dayanıyor; Ö04 tartışmalı | Ekip denetimi; ders sorumlusunun cevabı |
