# RoomMates — Final Aşaması Tasarım Kararları

Tarih: 2026-12-24. Ne yapılacağı [SRS](../../srs.md)'de yazıyor; bu belge yalnız **nasıl** yapılacağını ve SRS'nin açık bıraktığı kararları kaydeder. İş sırası ve testler [uygulama planında](../plans/2026-12-24-roommates-final.md).

## 1. Amaç

Vizedeki CRUD API'sini Bologna'nın (YZMSEC319) dokuz öğrenme çıktısını karşılayan, SRS'deki ürünün tamamını sunan bir uygulamaya dönüştürmek.

**Ayberk'in kararları (2026-12-24):**
- Hedef SRS'nin tamamı. Öncelik Bologna çekirdeği ve oda üyeliği.
- Yapay zekâ özelliği **mülakat koçu** (SRS A1).
- Kodu Ayberk ve Claude yazar. Ekip için anlatım notu sonra düşünülecek, bu planın dışında.

**Başarısızlık sayılacaklar (çalışsa bile):**
- Üyesi olmadığı özel odanın verisini id tahminiyle okuyabilen bir kullanıcı.
- Kaynağı olmayan ya da uydurma kaynak gösteren bir koç cevabı.
- Demo verisini silen bir şema geçişi.
- `main`'in herhangi bir anda gösterilemez durumda olması.

## 2. Bugünkü durum (2026-12-24 kontrolü)

`main` (`d3c545c`) GitHub'daki tek güncel dal; açık PR, issue ve CI yok. Derleniyor, açılıyor, 10 yol ve 401/403/404/400 cevapları beklendiği gibi. Test yok. Final için önemli bulgular:

| # | Bulgu | Sonucu | Çözüldüğü görev |
|---|---|---|---|
| B1 | MySQL'de durum ve tip sütunları `enum(...)` olarak açılmış; `ddl-auto=update` bunları genişletmiyor. Veri kopyasında `ROUND_1` yazınca `Data truncated for column 'status'` hatası alındı. | Yeni durum ekleyen her görev patlar | F1 |
| B2 | `GlobalExceptionHandler` bütün `Exception`'ları 500'e çeviriyor. Servisten çıkan `AccessDeniedException` ve giriş hatası da buna düşer. | 403 ve 401 yerine 500 | F2 |
| B3 | Servisler kimliği kullanıcı adıyla taşıyor (`findByUsername`), ama ADMIN kullanıcı adını değiştirebiliyor. | Token başkasının hesabını gösterebilir | F2 |
| B4 | Oda ve oturum listeleri özel odaları herkese gösteriyor. | Final yetki matrisi ihlali | F5, F8 |
| B5 | `RoomResponse.from` her oda için sahibini ayrı sorguyla çekiyor (N+1). | Liste yavaşlar | F4 |
| B6 | `StudyTimerRegistry` transaction bitmeden güncelleniyor; oda silinince temizlenmiyor. Kasım'dan kalma 5 oturum hâlâ RUNNING. | Bellek ve veritabanı ayrışır | F17 |
| B7 | Video sırası ve (finalde) oda doluluğu "say, sonra ekle" ile hesaplanıyor. | Eşzamanlı iki istek kuralı deler | F6, F8 |

## 3. Kararlar

| # | Karar | Neden | Elenen seçenek |
|---|---|---|---|
| D1 | Repository'ler `EntityManager` ile kalır. | Hocanın yazılı kontrol listesi Spring Data'yı yasaklıyor. Bologna Ö04 ise Spring Data JPA diyor. Çelişkiyi yalnız hoca çözebilir; arayüzler sayesinde geçiş sonradan yapılabilir (F24). | Şimdiden Spring Data'ya geçmek |
| D2 | Spring Boot **4.1.2** kalır, Spring AI **2.0.4**. | Spring AI 2.1 Boot 4.2 istiyor; 2.0 hattı 4.1'i destekliyor. Projenin kopyasında derlendi ve açıldı. | Boot 4.2 + Spring AI 2.1 |
| D3 | Şemayı **Flyway** yönetir; `ddl-auto=validate`. Dolu veritabanı sürüm 1 sayılır (`baseline-on-migrate`), boş veritabanı V1'den kurulur. | B1. Her iki yol 24 Aralık'ta geçici bir MySQL'de denendi: 40 oda korundu, boş veritabanı da kuruldu. | `ddl-auto=update` ile sürmek |
| D4 | Enum'lar `VARCHAR(20)`; `hibernate.type.prefer_native_enum_types=false`. | Yeni değer şema değişikliği istemez. | Her durumda `ALTER ... ENUM` |
| D5 | JWT'nin `sub` alanı **kullanıcı id'sidir**. Roller ve aktiflik her istekte veritabanından okunur. | B3. Ayrıca SRS §3.1: devre dışı hesabın token'ı sonraki istekte reddedilir. Bedeli istek başına bir sorgu. | Rolleri token'a yazmak |
| D6 | Oda yetkisi tek yerde: `RoomAccess` bileşeni. Yönetim işlemleri `@PreAuthorize`. | Kural beş modülde tekrar yazılmaz; Bologna 10. haftadaki "metot güvenliği" de gösterilir. | Her serviste ayrı kontrol |
| D7 | Çalışma ve mülakat yolları düz kalır (`/api/study-sessions`). `roomId` verilmezse yalnız üyesi olunan odaların kayıtları döner. | Var olan sözleşme ve Postman bozulmaz (SRS A5). | `/api/rooms/{id}/...` altına taşımak |
| D8 | Listeler `PageResponse` nesnesi döner; `sort` yalnız izinli alanları kabul eder. | JPQL'de `ORDER BY` parametreyle bağlanamaz; izin listesi olmazsa enjeksiyon açığı olur. | Dizi dönüp sayfa bilgisini başlıkta taşımak |
| D9 | Servisler `RoomEvent` yayınlar; WebSocket yayını `AFTER_COMMIT` dinleyicisindedir (transaction dışı olan evre ve çevrimiçilik olayları hemen yayınlanır). | Geri alınan işlem kimseye duyurulmaz; iş kodu WebSocket'i bilmez. | Servisten doğrudan `SimpMessagingTemplate` |
| D10 | STOMP güvenliği iki kanal kesicisiyle (kimlik, abonelik). `@EnableWebSocketSecurity` kullanılmaz. | O anotasyon CONNECT'te CSRF token'ı zorunlu kılıyor ve kapatılamıyor; bizde kimlik çerezde değil. | `@EnableWebSocketSecurity` |
| D11 | Dil modeli yerelde, **Ollama** ile. Sohbet `qwen3.5:4b`, embedding `bge-m3`; F11'deki ölçüm sonucuna göre değişebilir. | Kişisel veri dışarı çıkmaz, maliyet yok, internetsiz sunulabilir. 6 GB ekran kartına sığıyor (3,3 + 1,2 GB). | Bulut API |
| D12 | Vektör deposu `SimpleVectorStore`, dosyaya kaydedilir. | Yaklaşık 100 parça için yeterli. Spring belgeleri üretim için önermiyor; sınır final raporuna yazılır. | İkinci veritabanı (pgvector) |
| D13 | Koçun beklenen maddelerini ve kaynak listesini model yazmaz. Model yalnız not cümlelerinin numarasını döner; sunucu denetler, cümleyi nottan aynen koyar ve kaynağı ondan çıkarır (25 Aralık, F11b). | Uydurma madde ve kaynak imkânsızlaşır. İlk tasarımda maddeleri model yazıyordu ve %17'si nota tam dayanmadı. | Maddeyi ya da kaynağı serbest metin istemek |
| D14 | Koç önerisini yalnız o turun mülakatçısı görür. | Öneri beklenen cevabı içeriyor; aday görürse mülakat anlamsızlaşır. Kural o oturumu korur: aday aynı konuyla, rolleri değişik ikinci bir oturum açıp benzer bir öneri alabilir. Bu bilinen bir sınırdır; notlar depoda açık olduğu ve konu başka sözcüklerle yazılabildiği için ek denetim bir şey kazandırmaz. İki tur aynı konu ve kategoriyi paylaştığı için ikinci turun adayı, birinci turda mülakatçıyken öneri görmüş olabilir; bu da bilinen bir sınırdır. | Odadaki herkese açmak |
| D15 | Hesap silinince sahibi olunan odalar silinir (SRS A2). SRS A7–A9'daki taslak değerler aynen geçerli. | SRS'nin varsayımı; devretme yeni bir akış ister. | Moderatöre devretmek |

## 4. Mimari

Vizedeki kalıp sürer: `Controller → Service (arayüz + Impl) → Repository (arayüz + Impl)`. Bir servis başka modülün servisini değil repository'sini kullanır. Yeni paketler:

```
com.roommates
├── auth       kayıt, giriş
├── account    /api/me: profil, parola, silme, geçmiş
├── room       + üyelik, davet, engel, RoomAccess, RoomDeletionService
├── message    oda sohbeti
├── playback   ortak oynatma durumu
├── coach      bilgi tabanı, arama, model çağrısı, kullanım sınırı
├── realtime   STOMP yapılandırması, kesiciler, olay yayını, çevrimiçi üyeler
└── common     + web (sayfalama), security (JWT), event (RoomEvent)
```

**Mülakat koçu akışı:** mülakatçı isteği → rol ve günlük sınır kontrolü → konu + kategoriyle vektör araması → parça yoksa 400, model çağrılmaz → parçalar cümlelere ayrılıp numaralanır ve isteme konur → model soruyu, devam sorusunu ve 3-5 cümle numarasını şemalı JSON ile döner → sunucu numaraları doğrular, cümleleri nottan koyar → süre ve token kaydedilir → cevap. Model çağrısı sırasında veritabanı transaction'ı açık tutulmaz.

## 5. Uygulayıcıya bırakılanlar

Metot gövdeleri, JPQL yazımı, Türkçe hata mesajlarının tam metni (var olanların diliyle), bilgi notlarının içeriği (F9'daki liste ve kurallar içinde).

## 6. Açık tek soru (hocaya)

Finalde Spring Data JPA kullanılmalı mı, yoksa vizedeki yasak sürüyor mu? Cevap gelene kadar D1 geçerli.
