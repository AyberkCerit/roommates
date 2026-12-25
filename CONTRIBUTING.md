# Katkı Kuralları

Bu belge ekip üyeleri ve yapay zekâ asistanları içindir. Çalıştırma ve test için [README](README.md), gereksinimler için [SRS](docs/srs.md), kararlar için [final tasarımı](docs/superpowers/specs/2026-12-24-roommates-final-design.md) geçerlidir. Vize aşamasının iş bölümü ve asistan brifingi kayıt olarak [görev dağılımı](docs/gorev-dagilimi.md) ve [brifing](docs/yapay-zeka-brifingi.md) belgelerinde durur.

## Çalışma akışı

- Herkes doğrudan `main`'e push eder. PR ve onay yok; herkes kendi modülünden sorumludur.
- Herkes yalnız kendi paketlerinde çalışır (aşağıdaki tablo). Başkasının dosyası gerekiyorsa sahibine sorulur.
- Commit mesajları İngilizce, Conventional Commits: `feat(room): add JPQL filter by type`, `fix(security): return JSON 401`.
- Belgelerde "birleşti" ya da "birleşmiş olmalı", görevin `main`'e push edilmiş olması demektir. Bekleme yalnız Aşama 1'de (ortak temel: G3–G8) var; G8 `main`'e gelince kimse kimseyi beklemez. Ayrıntı: `docs/gorev-dagilimi.md` §3.

### Push etmeden önce

```bash
git pull --rebase          # önce başkalarının değişikliklerini al
./mvnw -q verify           # derleme ve testler geçmeli (README, "Testleri çalıştırma")
git push
```

- Push reddedilirse (`non-fast-forward`) yeniden `git pull --rebase` yapıp tekrar push edin. `git push --force` **kullanılmaz**: başkasının işini siler.
- Rebase'de çakışma çıkarsa ve dosya sizin değilse, kendi değişikliğinizi o dosyadan geri alıp sahibine haber verin.

### Push kontrol listesi

- [ ] `@Autowired` yok, Spring Data yok, controller'da repository yok
- [ ] `@Transactional` importu `org.springframework.transaction.annotation.Transactional`
- [ ] Entity'de her alanda `@Column`
- [ ] Commit mesajında karşılanan M maddeleri yazıldı (ör. gövdede `M18, M19`)
- [ ] `./mvnw verify` geçiyor
- [ ] Uygulama açılıyor ve endpoint'ler Postman ya da Swagger'da beklenen kodları dönüyor

Yasaklı desen taraması (çıktı boş olmalı):

```bash
grep -rnE "@Autowired|JpaRepository|CrudRepository|PersistenceContext|jakarta.transaction.Transactional|com.fasterxml.jackson.databind" src/main/java
```

## Paket sahipliği

| Harf | Kişi | Modül | Paketler |
|---|---|---|---|
| A | Şevval | Kullanıcılar ve güvenlik | `user/`, `common/security/` |
| B | Pınar | Odalar ve video kuyruğu | `room/`, `video/` |
| C | Adem | Çalışma oturumları ve hata yönetimi | `study/`, `common/error/`, `postman/` (birleşik koleksiyon) |
| D | Ayberk | Mülakat oturumları, yapılandırma, belgeleme | `interview/`, `common/config/OpenApiConfig`, `README.md` |

### Başkasının paketine dokunmadan önce sahibine sor

Sık paylaşılan dosyalar:

- `SecurityConfig`: A
- `GlobalExceptionHandler`: C
- `RoomServiceImpl`: B
- `application.yml`, `application-dev.yml`, `application-prod.yml`: iskelet; actuator/`info` ayarları için D

## Kurulum

[README.md](README.md) "Kurulum" bölümünü izleyin. `.env.local` repoya girmez.
