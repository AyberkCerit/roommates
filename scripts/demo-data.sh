#!/usr/bin/env bash
# Sunum için örnek veri ekler. Her şeyi REST API üzerinden yapar, yani doğrulama
# ve iş kuralları normal isteklerdeki gibi çalışır. Uygulama açık olmalı.
# Kullanım: scripts/demo-data.sh
# İki aşama var; her biri kendi işaret odası varsa atlanır, yani betik tekrar çalıştırılabilir.
# Bütün veriler uydurmadır. Yeni kullanıcıların parolası: Demo.2026!
set -uo pipefail
source "$(dirname "${BASH_SOURCE[0]}")/creds.sh"
BASE="${BASE_URL:-http://localhost:8080}"
DEMO_PAROLA="Demo.2026!"

istek() { # istek KIMLIK METOT YOL [GOVDE] -> cevap gövdesi; hata olursa ekrana yazar
  local kimlik="$1" metot="$2" yol="$3" govde="${4:-}" cikti kod
  cikti=$(curl -s -w '\n%{http_code}' -u "$kimlik" -X "$metot" "$BASE$yol" \
    -H 'Content-Type: application/json' ${govde:+-d "$govde"})
  kod="${cikti##*$'\n'}"; cikti="${cikti%$'\n'*}"
  if [[ "$kod" != 2* ]]; then echo "  ! $metot $yol -> $kod $(jq -r '.message // empty' <<<"$cikti")" >&2; fi
  printf '%s' "$cikti"
}
id_of() { jq -r '.id // empty'; }
oda_var_mi() { istek "$V" GET /api/rooms | jq -e --arg ad "$1" '.[] | select(.name == $ad)' >/dev/null; }
kullanici_id() { istek "$A" GET /api/users | jq -r --arg ad "$1" '.[] | select(.username == $ad) | .id'; }
demo() { echo "$1:$DEMO_PAROLA"; } # demo kullanıcısının kimliği

kullanici() { # kullanici AD GORUNEN_AD ETKIN ROL... -> id (varsa mevcut id)
  local ad="$1" gorunen="$2" etkin="$3"; shift 3
  local id; id=$(kullanici_id "$ad")
  if [[ -z "$id" ]]; then
    local roller; roller=$(printf '"%s",' "$@"); roller="[${roller%,}]"
    id=$(istek "$A" POST /api/users \
      "{\"username\":\"$ad\",\"password\":\"$DEMO_PAROLA\",\"email\":\"$ad@example.com\",\"displayName\":\"$gorunen\",\"roles\":$roller,\"enabled\":$etkin}" | id_of)
    echo "  $ad -> id $id" >&2
  fi
  echo "$id"
}
oda() { # oda KIMLIK AD ACIKLAMA TIP GORUNURLUK MAKS [KAPANIS] -> id
  local kapanis=""; [[ -n "${7:-}" ]] && kapanis=",\"closesAt\":\"$7\""
  local id; id=$(istek "$1" POST /api/rooms \
    "{\"name\":\"$2\",\"description\":\"$3\",\"type\":\"$4\",\"visibility\":\"$5\",\"maxMembers\":$6$kapanis}" | id_of)
  echo "  [$4] $2 -> id $id (${1%%:*})" >&2; echo "$id"
}
video() { # video KIMLIK ODA YOUTUBE_ID BASLIK
  istek "$1" POST "/api/rooms/$2/videos" "{\"youtubeVideoId\":\"$3\",\"title\":\"$4\"}" >/dev/null \
    && echo "  oda $2: $4" >&2
}
oturum() { # oturum KIMLIK ODA BASLIK ODAK MOLA TUR -> id
  local id; id=$(istek "$1" POST /api/study-sessions \
    "{\"title\":\"$3\",\"roomId\":$2,\"focusMinutes\":$4,\"breakMinutes\":$5,\"rounds\":$6}" | id_of)
  echo "  $3 -> id $id" >&2; echo "$id"
}
oturum_durumu() { # oturum_durumu ID DURUM...  (PLANNED -> RUNNING -> FINISHED sırasıyla)
  local id="$1"; shift
  for d in "$@"; do istek "$E" PATCH "/api/study-sessions/$id" "{\"status\":\"$d\"}" >/dev/null; done
  echo "  oturum $id -> ${*: -1}" >&2
}
mulakat() { # mulakat ODA MULAKATCI ADAY KONU KATEGORI ZAMAN [DURUM] -> id
  local id; id=$(istek "$E" POST /api/interview-sessions \
    "{\"roomId\":$1,\"interviewerId\":$2,\"candidateId\":$3,\"topic\":\"$4\",\"category\":\"$5\",\"scheduledAt\":\"$6\"}" | id_of)
  if [[ -n "${7:-}" && -n "$id" ]]; then istek "$E" PATCH "/api/interview-sessions/$id" "{\"status\":\"$7\"}" >/dev/null; fi
  echo "  [$5] $4 -> id $id ${7:-SCHEDULED}" >&2
}

asama1() {
  echo "== Aşama 1"
  echo "Kullanıcılar (admin ile)"
  local ZEYNEP MERT ELIF EDITOR_ID
  ZEYNEP=$(kullanici zeynep "Zeynep Kaya" true ROLE_VIEWER ROLE_EDITOR)
  MERT=$(kullanici mert "Mert Demir" true ROLE_VIEWER ROLE_EDITOR)
  ELIF=$(kullanici elif "Elif Şahin" true ROLE_VIEWER)
  EDITOR_ID=$(kullanici_id editor)

  echo "Odalar"
  local SPRING VERI VT DERS BELGESEL JAVA IK
  SPRING=$(oda "$E" "Spring Boot Vize Hazırlığı" "Katmanlı mimari ve REST tekrarı" STUDY PUBLIC 10)
  VERI=$(oda "$E" "Veri Yapıları Çalışma Grubu" "Ağaçlar, graflar, hash tabloları" STUDY PRIVATE 5)
  VT=$(oda "$E" "Veritabanı Final Kampı" "SQL, normalizasyon, transaction" STUDY PUBLIC 15 "2027-01-15T18:00:00Z")
  DERS=$(oda "$E" "Ders Videoları İzleme" "Hafta hafta ders kayıtları" WATCH PUBLIC 20)
  BELGESEL=$(oda "$E" "Cuma Belgesel Gecesi" "Bilim belgeselleri" WATCH PRIVATE 8 "2026-12-31T21:00:00Z")
  JAVA=$(oda "$E" "Java Teknik Mülakat Provası" "Staj mülakatlarına hazırlık" INTERVIEW PRIVATE 2)
  IK=$(oda "$E" "Davranışsal Mülakat Pratiği" "İK sorularına hazırlık" INTERVIEW PUBLIC 4)

  echo "Video kuyrukları"
  video "$E" "$DERS" "spRgBt01aXq" "Hafta 1 - Spring Boot'a giriş"
  video "$E" "$DERS" "spRgBt02bYw" "Hafta 2 - Bean ve bağımlılık enjeksiyonu"
  video "$E" "$DERS" "spRgBt03cZe" "Hafta 3 - JPA ve EntityManager"
  video "$E" "$DERS" "spRgBt04dWr" "Hafta 4 - @Transactional"
  video "$E" "$DERS" "spRgBt05eVt" "Hafta 5 - Spring Security"
  video "$E" "$BELGESEL" "blgSl01_kAy" "Evrenin kısa tarihi"
  video "$E" "$BELGESEL" "blgSl02-mNb" "Okyanusların derinlikleri"
  video "$E" "$BELGESEL" "blgSl03_pQc" "Yapay zekânın hikâyesi"

  echo "Çalışma oturumları"
  local BITEN SURAN
  oturum "$E" "$SPRING" "Controller ve Service tekrarı" 25 5 4 >/dev/null
  BITEN=$(oturum "$E" "$SPRING" "Repository ve JPQL" 50 10 2)
  SURAN=$(oturum "$E" "$VERI" "Ağaç dolaşma soruları" 30 5 3)
  oturum "$E" "$VT" "Normalizasyon alıştırmaları" 45 15 2 >/dev/null
  oturum_durumu "$BITEN" RUNNING FINISHED
  oturum_durumu "$SURAN" RUNNING

  echo "Mülakat oturumları"
  mulakat "$JAVA" "$EDITOR_ID" "$ZEYNEP" "Spring Boot temelleri" TECHNICAL "2026-11-20T10:00:00Z"
  mulakat "$JAVA" "$ZEYNEP" "$MERT" "Veri yapıları ve algoritmalar" TECHNICAL "2026-11-21T14:00:00Z"
  mulakat "$IK" "$MERT" "$ELIF" "Takım çalışması" BEHAVIORAL "2026-11-22T11:00:00Z"
}

asama2() {
  echo "== Aşama 2"
  echo "Kullanıcılar (admin ile)"
  local ZEYNEP MERT ELIF AHMET SELIN BURAK DENIZ CAN EDITOR_ID
  ZEYNEP=$(kullanici zeynep "Zeynep Kaya" true ROLE_VIEWER ROLE_EDITOR)
  MERT=$(kullanici mert "Mert Demir" true ROLE_VIEWER ROLE_EDITOR)
  ELIF=$(kullanici elif "Elif Şahin" true ROLE_VIEWER)
  AHMET=$(kullanici ahmet "Ahmet Yıldız" true ROLE_VIEWER ROLE_EDITOR)
  SELIN=$(kullanici selin "Selin Arslan" true ROLE_VIEWER)
  BURAK=$(kullanici burak "Burak Öztürk" true ROLE_VIEWER ROLE_EDITOR)
  DENIZ=$(kullanici deniz "Deniz Çelik" true ROLE_VIEWER)
  CAN=$(kullanici can "Can Aydın" false ROLE_VIEWER)   # pasif hesap: doğru parolayla da 401
  EDITOR_ID=$(kullanici_id editor)
  local Z M AH B; Z=$(demo zeynep); M=$(demo mert); AH=$(demo ahmet); B=$(demo burak)

  echo "Odalar (farklı sahiplerle)"
  local ISLETIM MAT YMP INGILIZCE ALGO KONF FILM MUZIK BACKEND FRONTEND STAJ
  ISLETIM=$(oda "$Z" "İşletim Sistemleri Tekrarı" "Süreçler, iş parçacıkları, bellek yönetimi" STUDY PUBLIC 12)
  MAT=$(oda "$Z" "Sabah Matematik Kulübü" "Lineer cebir ve olasılık" STUDY PUBLIC 25)
  YMP=$(oda "$M" "Yazılım Mühendisliği Proje Grubu" "SRS, UML ve sprint planlama" STUDY PRIVATE 6)
  INGILIZCE=$(oda "$AH" "İngilizce Konuşma Pratiği" "Teknik İngilizce ve sunum provası" STUDY PUBLIC 8 "2026-12-20T17:00:00Z")
  ALGO=$(oda "$M" "Algoritma Görselleştirme Videoları" "Sıralama ve graf algoritmaları animasyonları" WATCH PUBLIC 30)
  KONF=$(oda "$AH" "Konferans Kayıtları" "Yazılım konferanslarından seçme konuşmalar" WATCH PUBLIC 50)
  FILM=$(oda "$B" "Hafta Sonu Film Kulübü" "Bilim kurgu klasikleri" WATCH PRIVATE 10 "2027-02-28T20:00:00Z")
  MUZIK=$(oda "$Z" "Ders Çalışırken Müzik" "Odaklanma listeleri" WATCH PUBLIC 40)
  BACKEND=$(oda "$B" "Backend Mülakat Simülasyonu" "REST, veritabanı ve sistem tasarımı soruları" INTERVIEW PUBLIC 3)
  FRONTEND=$(oda "$AH" "Frontend Mülakat Provası" "JavaScript ve React soruları" INTERVIEW PRIVATE 2)
  STAJ=$(oda "$E" "Staj Başvurusu Hazırlık" "Özgeçmiş ve davranışsal sorular" INTERVIEW PUBLIC 6)

  echo "Video kuyrukları (farklı ekleyenlerle)"
  video "$M"  "$ALGO" "alGoViz01aB" "Kabarcık sıralaması adım adım"
  video "$M"  "$ALGO" "alGoViz02cD" "Hızlı sıralama ve pivot seçimi"
  video "$Z"  "$ALGO" "alGoViz03eF" "Birleştirmeli sıralama"
  video "$AH" "$ALGO" "alGoViz04gH" "Genişlik öncelikli arama (BFS)"
  video "$B"  "$ALGO" "alGoViz05iJ" "Dijkstra en kısa yol"
  video "$M"  "$ALGO" "alGoViz06kL" "İkili arama ağacına ekleme"
  video "$AH" "$KONF" "kOnfKyt01mN" "Mikroservislere geçiş deneyimleri"
  video "$AH" "$KONF" "kOnfKyt02pQ" "Veritabanı indekslerini anlamak"
  video "$E"  "$KONF" "kOnfKyt03rS" "Temiz kod üzerine"
  video "$Z"  "$KONF" "kOnfKyt04tU" "Güvenli parola saklama"
  video "$B"  "$FILM" "fiLmKlb01vW" "Film 1 - Uzay yolculuğu"
  video "$B"  "$FILM" "fiLmKlb02xY" "Film 2 - Zaman makinesi"
  video "$B"  "$FILM" "fiLmKlb03zA" "Film 3 - Yapay zekâ"
  video "$Z"  "$MUZIK" "muZikLs01bC" "Lo-fi çalışma listesi"
  video "$Z"  "$MUZIK" "muZikLs02dE" "Klasik müzik ile odaklanma"
  video "$M"  "$MUZIK" "muZikLs03fG" "Doğa sesleri"

  echo "Çalışma oturumları"
  local o
  oturum "$Z" "$ISLETIM" "Süreç zamanlama algoritmaları" 25 5 4 >/dev/null
  o=$(oturum "$Z" "$ISLETIM" "Kilitlenme (deadlock) soruları" 40 10 3); oturum_durumu "$o" RUNNING FINISHED
  o=$(oturum "$Z" "$MAT" "Matris işlemleri" 30 5 2); oturum_durumu "$o" RUNNING FINISHED
  oturum "$Z" "$MAT" "Olasılık dağılımları" 30 5 3 >/dev/null
  o=$(oturum "$M" "$YMP" "Sprint planlama toplantısı" 60 10 1); oturum_durumu "$o" RUNNING
  oturum "$M" "$YMP" "UML sınıf diyagramı" 45 10 2 >/dev/null
  o=$(oturum "$AH" "$INGILIZCE" "Sunum provası" 20 5 3); oturum_durumu "$o" RUNNING FINISHED
  oturum "$E" "$INGILIZCE" "Teknik kelime tekrarı" 15 3 6 >/dev/null

  echo "Mülakat oturumları (farklı durumlarla)"
  mulakat "$BACKEND" "$BURAK" "$AHMET" "REST API tasarımı" TECHNICAL "2026-11-12T09:00:00Z" COMPLETED
  mulakat "$BACKEND" "$AHMET" "$BURAK" "SQL ve indeksler" TECHNICAL "2026-11-18T13:00:00Z" IN_PROGRESS
  mulakat "$BACKEND" "$EDITOR_ID" "$SELIN" "Sistem tasarımı" TECHNICAL "2026-11-25T15:00:00Z"
  mulakat "$FRONTEND" "$AHMET" "$DENIZ" "JavaScript temelleri" TECHNICAL "2026-11-19T10:30:00Z"
  mulakat "$FRONTEND" "$MERT" "$ZEYNEP" "Zor bir takım arkadaşıyla çalışmak" BEHAVIORAL "2026-11-26T11:00:00Z"
  mulakat "$STAJ" "$ZEYNEP" "$ELIF" "Neden bu şirket?" BEHAVIORAL "2026-11-13T14:00:00Z" COMPLETED
  mulakat "$STAJ" "$BURAK" "$DENIZ" "Başarısızlıktan öğrenmek" BEHAVIORAL "2026-11-27T16:00:00Z"
  mulakat "$STAJ" "$EDITOR_ID" "$CAN" "Kariyer hedefleri" BEHAVIORAL "2026-12-02T10:00:00Z"
}

videolar() { # videolar KIMLIK ODA ONEK BASLIK...  (YouTube kimliği: önek + sıra no, 11 karakter)
  local kimlik="$1" oda_id="$2" onek="$3" n=0; shift 3
  for baslik in "$@"; do n=$((n + 1)); video "$kimlik" "$oda_id" "$(printf '%s%0*d' "$onek" $((11 - ${#onek})) "$n")" "$baslik"; done
}

asama3() {
  echo "== Aşama 3"
  echo "Kullanıcılar (admin ile)"
  local ZEYNEP MERT ELIF AHMET SELIN BURAK DENIZ ECE KEREM IREM ONUR CEREN BARIS EDITOR_ID
  ZEYNEP=$(kullanici_id zeynep); MERT=$(kullanici_id mert); ELIF=$(kullanici_id elif)
  AHMET=$(kullanici_id ahmet); SELIN=$(kullanici_id selin); BURAK=$(kullanici_id burak)
  DENIZ=$(kullanici_id deniz); EDITOR_ID=$(kullanici_id editor)
  ECE=$(kullanici ece "Ece Koç" true ROLE_VIEWER ROLE_EDITOR)
  KEREM=$(kullanici kerem "Kerem Aksoy" true ROLE_VIEWER ROLE_EDITOR)
  IREM=$(kullanici irem "İrem Güneş" true ROLE_VIEWER)
  ONUR=$(kullanici onur "Onur Polat" true ROLE_VIEWER)
  CEREN=$(kullanici ceren "Ceren Yalçın" true ROLE_VIEWER)
  BARIS=$(kullanici baris "Barış Kılıç" false ROLE_VIEWER)   # ikinci pasif hesap
  local Z M AH B EC K; Z=$(demo zeynep); M=$(demo mert); AH=$(demo ahmet); B=$(demo burak); EC=$(demo ece); K=$(demo kerem)

  echo "Odalar"
  local AG FIZIK ML MOBIL GUVENLIK GECE PY DOCKER TARIH ANIM GIT VERIBILIM MOBILMUL YONETICI AKRAN
  AG=$(oda "$EC" "Bilgisayar Ağları Çalışması" "OSI katmanları, TCP/IP, alt ağlar" STUDY PUBLIC 14)
  FIZIK=$(oda "$K" "Fizik 2 Problem Çözümü" "Elektrik ve manyetizma soruları" STUDY PUBLIC 20)
  ML=$(oda "$EC" "Makine Öğrenmesi Okuma Grubu" "Haftada bir makale" STUDY PRIVATE 7)
  MOBIL=$(oda "$K" "Mobil Programlama Atölyesi" "Android ve Kotlin uygulamaları" STUDY PUBLIC 16 "2027-01-30T18:00:00Z")
  GUVENLIK=$(oda "$B" "Siber Güvenlik Temelleri" "Kimlik doğrulama, şifreleme, OWASP" STUDY PUBLIC 18)
  GECE=$(oda "$Z" "Gece Kütüphanesi" "Sessiz çalışma, kamera açık" STUDY PUBLIC 50)
  PY=$(oda "$EC" "Python Eğitim Serisi" "Sıfırdan Python" WATCH PUBLIC 45)
  DOCKER=$(oda "$K" "Docker ve Kubernetes Videoları" "Konteyner temelleri" WATCH PUBLIC 25)
  TARIH=$(oda "$M" "Tarih Belgeselleri" "Antik çağdan bugüne" WATCH PRIVATE 12)
  ANIM=$(oda "$AH" "Animasyon Gecesi" "Kısa animasyon filmleri" WATCH PUBLIC 15 "2026-12-15T20:00:00Z")
  GIT=$(oda "$E" "Git ve GitHub Dersleri" "Dal, birleştirme, pull request" WATCH PUBLIC 35)
  VERIBILIM=$(oda "$EC" "Veri Bilimi Mülakat Provası" "İstatistik ve SQL soruları" INTERVIEW PUBLIC 4)
  MOBILMUL=$(oda "$K" "Mobil Geliştirici Mülakatı" "Android yaşam döngüsü ve mimari" INTERVIEW PRIVATE 2)
  YONETICI=$(oda "$B" "Yönetici Adayı Görüşmesi" "Liderlik ve iletişim" INTERVIEW PRIVATE 3)
  AKRAN=$(oda "$Z" "Akran Mülakat Kulübü" "Öğrenciler birbirini mülakata alır" INTERVIEW PUBLIC 10)

  echo "Video kuyrukları"
  videolar "$EC" "$PY" "pyEgt" "Python kurulumu" "Değişkenler ve tipler" "Listeler ve sözlükler" \
    "Fonksiyonlar" "Sınıflar ve nesneler" "Dosya işlemleri" "Hata yakalama" "Modüller ve paketler"
  videolar "$K" "$DOCKER" "dkrK8" "Konteyner nedir?" "İlk Dockerfile" "Docker Compose" \
    "Kubernetes pod ve deployment" "Servisler ve ingress"
  videolar "$M" "$TARIH" "trhBlg" "Mezopotamya uygarlıkları" "Antik Mısır" "Roma İmparatorluğu" "Orta Çağ Avrupası"
  videolar "$AH" "$ANIM" "anmGc" "Kısa film 1 - Kağıt uçak" "Kısa film 2 - Robot ve çiçek" "Kısa film 3 - Ay yolculuğu"
  videolar "$E" "$GIT" "gitDrs" "Git'e giriş" "Commit ve log" "Dallar (branch)" "Birleştirme ve çakışma" \
    "Uzak depolar" "Pull request akışı" "Rebase ne zaman kullanılır?"
  videolar "$EC" "$(oda_id "Algoritma Görselleştirme Videoları")" "alGoEk" "Yığın (heap) yapısı" "Dinamik programlama: sırt çantası"
  videolar "$K" "$(oda_id "Ders Videoları İzleme")" "spRgEk" "Hafta 6 - Actuator ve izleme" "Hafta 7 - OpenAPI ve Swagger"

  echo "Çalışma oturumları"
  local o
  oturum "$EC" "$AG" "Alt ağ hesaplama" 30 5 4 >/dev/null
  o=$(oturum "$EC" "$AG" "TCP el sıkışma" 25 5 2); oturum_durumu "$o" RUNNING FINISHED
  o=$(oturum "$K" "$FIZIK" "Coulomb yasası soruları" 45 10 3); oturum_durumu "$o" RUNNING FINISHED
  oturum "$K" "$FIZIK" "Manyetik alan soruları" 45 10 3 >/dev/null
  o=$(oturum "$EC" "$ML" "Makale: dikkat mekanizması" 60 15 2); oturum_durumu "$o" RUNNING
  oturum "$EC" "$ML" "Makale: karar ağaçları" 60 15 2 >/dev/null
  o=$(oturum "$K" "$MOBIL" "İlk Android ekranı" 50 10 2); oturum_durumu "$o" RUNNING FINISHED
  oturum "$K" "$MOBIL" "RecyclerView ile liste" 50 10 2 >/dev/null
  o=$(oturum "$B" "$GUVENLIK" "Parola saklama yöntemleri" 30 5 3); oturum_durumu "$o" RUNNING FINISHED
  oturum "$B" "$GUVENLIK" "SQL enjeksiyonundan korunma" 30 5 3 >/dev/null
  o=$(oturum "$Z" "$GECE" "Gece seansı 1" 90 15 2); oturum_durumu "$o" RUNNING FINISHED
  o=$(oturum "$Z" "$GECE" "Gece seansı 2" 90 15 2); oturum_durumu "$o" RUNNING
  oturum "$Z" "$GECE" "Gece seansı 3" 90 15 2 >/dev/null
  oturum "$E" "$(oda_id "Spring Boot Vize Hazırlığı")" "Spring Security tekrarı" 25 5 4 >/dev/null

  echo "Mülakat oturumları"
  mulakat "$VERIBILIM" "$ECE" "$IREM" "İstatistik temelleri" TECHNICAL "2026-11-14T10:00:00Z" COMPLETED
  mulakat "$VERIBILIM" "$ECE" "$ONUR" "SQL pencere fonksiyonları" TECHNICAL "2026-11-24T13:30:00Z"
  mulakat "$VERIBILIM" "$KEREM" "$CEREN" "Veriyle hikâye anlatmak" BEHAVIORAL "2026-11-28T15:00:00Z"
  mulakat "$MOBILMUL" "$KEREM" "$AHMET" "Activity yaşam döngüsü" TECHNICAL "2026-11-17T11:00:00Z" IN_PROGRESS
  mulakat "$MOBILMUL" "$KEREM" "$DENIZ" "MVVM mimarisi" TECHNICAL "2026-12-01T09:30:00Z"
  mulakat "$YONETICI" "$BURAK" "$MERT" "Ekip yönetimi" BEHAVIORAL "2026-11-15T16:00:00Z" COMPLETED
  mulakat "$YONETICI" "$BURAK" "$ZEYNEP" "Çatışma çözme" BEHAVIORAL "2026-12-03T14:00:00Z"
  mulakat "$AKRAN" "$ZEYNEP" "$SELIN" "Bağlı listeler" TECHNICAL "2026-11-16T19:00:00Z" COMPLETED
  mulakat "$AKRAN" "$SELIN" "$ZEYNEP" "Kendini tanıt" BEHAVIORAL "2026-11-16T20:00:00Z" COMPLETED
  mulakat "$AKRAN" "$ELIF" "$IREM" "Yığın ve kuyruk" TECHNICAL "2026-11-23T19:00:00Z"
  mulakat "$AKRAN" "$ONUR" "$CEREN" "Zaman yönetimi" BEHAVIORAL "2026-11-30T19:00:00Z"
  mulakat "$AKRAN" "$EDITOR_ID" "$BARIS" "Nesne yönelimli programlama" TECHNICAL "2026-12-05T18:00:00Z"
}

oda_id() { istek "$V" GET /api/rooms | jq -r --arg ad "$1" '[.[] | select(.name == $ad)][0].id // empty'; }

[[ "${BASH_SOURCE[0]}" != "$0" ]] && return 0   # source edilirse yalnız fonksiyonları yükle
curl -sf "$BASE/actuator/health" >/dev/null || { echo "Uygulama açık değil: $BASE"; exit 1; }
if oda_var_mi "Spring Boot Vize Hazırlığı"; then echo "Aşama 1 zaten var, atlanıyor."; else asama1; fi
if oda_var_mi "İşletim Sistemleri Tekrarı"; then echo "Aşama 2 zaten var, atlanıyor."; else asama2; fi
if oda_var_mi "Bilgisayar Ağları Çalışması"; then echo "Aşama 3 zaten var, atlanıyor."; else asama3; fi
echo "Bitti. Yeni kullanıcıların parolası: $DEMO_PAROLA"
