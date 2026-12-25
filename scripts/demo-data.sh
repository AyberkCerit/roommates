#!/usr/bin/env bash
# Gösterim için örnek veri üretir. Her şeyi çalışan uygulamanın REST API'si üzerinden yapar.
# Kullanım: scripts/demo-data.sh   (uygulama dev profiliyle açık olmalı)
# Tekrar çalıştırılabilir. Sondaki listenin istekleri aynı cevabı versin diye bir prova sonrasında
# üyelikleri, rolleri, oda ayarlarını ve video sırasını geri alır; durumu ilerlemiş oturumun yerine
# yenisini açar. Aynı gün içinde, dokunulmamış veride hiçbir şey açmaz ve değiştirmez; sonraki günlerde
# geçmişte kalan planlı mülakatın tarihini ileri alır ve süresi dolan davet kodunun yerine yenisini üretir.
# Ortam değişkenleri:
#   BASE_URL              varsayılan http://localhost:8080
#   DEMO_ALLOW_REMOTE=1   localhost dışındaki bir adrese de yazmaya izin verir. Bu betik parolası
#                         herkesçe bilinen hesaplar açar; canlı ortamda kullanmayın.
#   SEED_AYSE_PASSWORD, SEED_MEHMET_PASSWORD   uygulamaya farklı parola verdiyseniz
set -uo pipefail

BASE="${BASE_URL:-http://localhost:8080}"
BASE="${BASE%/}"
DEMO_PAROLA="Demo.2026!"
AYSE_PAROLA="${SEED_AYSE_PASSWORD:-Ayse.2026!}"
MEHMET_PAROLA="${SEED_MEHMET_PASSWORD:-Mehmet.2026!}"

hata() { echo "HATA: $*" >&2; exit 1; }

for arac in curl jq; do
  command -v "$arac" >/dev/null 2>&1 || hata "'$arac' bulunamadı. Bu betik bash, curl ve jq ister."
done
# Windows'taki jq satır sonuna \r ekleyebilir.
jq() { command jq "$@" | tr -d '\r'; }

yerel_adres='^https?://(localhost|127\.0\.0\.1|\[::1\])(:[0-9]+)?(/.*)?$'
if [[ ! "$BASE" =~ $yerel_adres && "${DEMO_ALLOW_REMOTE:-}" != 1 ]]; then
  hata "$BASE yerel bir adres değil. Bu betik parolası yayımlanmış hesaplar açar; yine de istiyorsanız DEMO_ALLOW_REMOTE=1 verin."
fi

# --- HTTP ---------------------------------------------------------------------------------------
# istek KULLANICI METOT YOL [GOVDE]  -> KOD ve CEVAP değişkenlerini doldurur. KULLANICI "-" ise token yok.
# Gövde ve token curl'e ayar dosyası olarak standart girdiden gider (-K -): parola ve token komut
# satırında görünmez. printf kabuğun kendi komutudur. Gövde tek satır olmalıdır (jq -c).
KOD=""; CEVAP=""
kacir() { local m="${1//\\/\\\\}"; printf '%s' "${m//\"/\\\"}"; }
istek() {
  local kim="$1" metot="$2" yol="$3" govde="${4:-}" cikti token=""
  [[ "$kim" != - ]] && { local ad="TOKEN_$kim"; token="${!ad}"; }
  cikti=$({
      [[ -n "$token" ]] && printf 'header = "Authorization: Bearer %s"\n' "$token"
      printf 'data-binary = "%s"\n' "$(kacir "$govde")"
    } | curl -sS -g --noproxy 'localhost,127.0.0.1,::1' -w '\n%{http_code}' \
      -X "$metot" "$BASE$yol" -H 'Content-Type: application/json' -K -) || hata "$metot $yol gönderilemedi"
  KOD="${cikti##*$'\n'}"
  CEVAP="${cikti%$'\n'*}"
}
# gerekli KULLANICI METOT YOL [GOVDE]: 2xx dışındaki her cevap betiği durdurur.
gerekli() {
  istek "$@"
  [[ "$KOD" == 2* ]] || hata "$2 $3 ($1) -> $KOD $(jq -r '.message // empty' <<<"$CEVAP" 2>/dev/null)"
}
alan() { jq -r "$1" <<<"$CEVAP"; }

# --- Kullanıcılar -------------------------------------------------------------------------------
giris_dene() { # giris_dene AD PAROLA
  # Parola jq'ya ortam değişkeniyle verilir; argüman listesinde görünmez.
  istek - POST /api/auth/login "$(PAROLA="$2" jq -cn --arg u "$1" '{username:$u,password:env.PAROLA}')"
}
oturum_ac() { # oturum_ac AD: token ve id'yi TOKEN_AD, ID_AD değişkenlerine yazar
  printf -v "TOKEN_$1" '%s' "$(alan .accessToken)"
  gerekli "$1" GET /api/me
  printf -v "ID_$1" '%s' "$(alan .id)"
}
tohum_kullanici() { # tohum_kullanici AD PAROLA  (dev profilinin açtığı hesap)
  giris_dene "$1" "$2"
  [[ "$KOD" == 200 ]] || hata "$1 ile giriş yapılamadı ($KOD). Uygulama dev profiliyle mi açık? Parolayı değiştirdiyseniz SEED_$(tr '[:lower:]' '[:upper:]' <<<"$1")_PASSWORD verin."
  oturum_ac "$1"
}
demo_kullanici() { # demo_kullanici AD GORUNEN_AD  (yoksa kaydolur)
  giris_dene "$1" "$DEMO_PAROLA"
  if [[ "$KOD" == 401 ]]; then
    gerekli - POST /api/auth/register "$(PAROLA="$DEMO_PAROLA" jq -cn --arg u "$1" --arg d "$2" \
      '{username:$u,email:($u+"@example.com"),displayName:$d,password:env.PAROLA}')"
    echo "  kullanıcı açıldı: $1"
    giris_dene "$1" "$DEMO_PAROLA"
  fi
  [[ "$KOD" == 200 ]] || hata "$1 ile giriş yapılamadı ($KOD). Bu adda, parolası farklı bir hesap olabilir."
  oturum_ac "$1"
}

# --- Odalar ve üyelik ---------------------------------------------------------------------------
ODA_ID=""
oda() { # oda SAHIP AD ACIKLAMA TIP GORUNURLUK MAKS -> ODA_ID
  local sahip="$1" ad="$2"
  gerekli "$sahip" GET "/api/rooms?size=100&q=$(jq -rn --arg a "$ad" '$a|@uri')"
  CEVAP=$(jq -c --arg a "$ad" --arg s "$sahip" \
    '[.content[] | select(.name == $a and .ownerUsername == $s)][0] // {}' <<<"$CEVAP")
  ODA_ID=$(alan '.id // empty')
  if [[ -z "$ODA_ID" ]]; then
    gerekli "$sahip" POST /api/rooms "$(jq -cn --arg n "$ad" --arg d "$3" --arg t "$4" --arg v "$5" \
      --argjson m "$6" '{name:$n,description:$d,type:$t,visibility:$v,maxMembers:$m}')"
    ODA_ID=$(alan .id)
    echo "  oda açıldı: $ad ($sahip)"
  elif [[ "$(alan .visibility)" != "$5" || "$(alan .maxMembers)" -lt "$6" ]]; then
    gerekli "$sahip" PATCH "/api/rooms/$ODA_ID" \
      "$(jq -cn --arg v "$5" --argjson m "$6" '{visibility:$v,maxMembers:$m}')"
  fi
}
ROL=""
uye_rolu() { # uye_rolu SAHIP ODA AD -> ROL (üye değilse boş)
  gerekli "$1" GET "/api/rooms/$2/members?size=100"
  ROL=$(jq -r --arg a "$3" '[.content[] | select(.username == $a)][0].role // empty' <<<"$CEVAP")
}
engelli_mi() { # engelli_mi SAHIP ODA AD
  gerekli "$1" GET "/api/rooms/$2/bans?size=100"
  [[ -n "$(jq -r --arg a "$3" '.content[] | select(.username == $a) | .userId' <<<"$CEVAP")" ]]
}
engeli_kaldir() { # engeli_kaldir SAHIP ODA AD
  local ad="ID_$3"
  if engelli_mi "$1" "$2" "$3"; then
    gerekli "$1" DELETE "/api/rooms/$2/bans/${!ad}"
  fi
}
katil() { # katil AD ODA [DAVET_KODU]  (zaten üyeyse sunucu var olan üyeliği döndürür)
  local govde=""
  [[ -n "${3:-}" ]] && govde=$(KOD_ENV="$3" jq -cn '{inviteCode:env.KOD_ENV}')
  gerekli "$1" POST "/api/rooms/$2/members" "$govde"
}
uye_olsun() { # uye_olsun SAHIP ODA AD  (açık oda)
  uye_rolu "$1" "$2" "$3"
  if [[ -z "$ROL" ]]; then
    engeli_kaldir "$1" "$2" "$3"
    katil "$3" "$2"
  fi
}
uye_olmasin() { # uye_olmasin SAHIP ODA AD  (kendisi ayrılır, engel oluşmaz)
  local ad="ID_$3"
  uye_rolu "$1" "$2" "$3"
  if [[ -n "$ROL" ]]; then
    gerekli "$3" DELETE "/api/rooms/$2/members/${!ad}"
  fi
}
yalniz_bunlar() { # yalniz_bunlar SAHIP ODA AD...  iki kişilik odada yeri başkası tutmasın
  local sahip="$1" oda_id="$2" id; shift 2
  gerekli "$sahip" GET "/api/rooms/$oda_id/members?size=100"
  for id in $(jq -r --arg izinli "$*" \
      '.content[] | select(.username as $u | ($izinli | split(" ") | index($u)) == null) | .userId' <<<"$CEVAP"); do
    gerekli "$sahip" DELETE "/api/rooms/$oda_id/members/$id"
    gerekli "$sahip" DELETE "/api/rooms/$oda_id/bans/$id"
  done
}
KOD_DAVET=""
davet_kodu() { # davet_kodu SAHIP ODA  listenin başındaki (en yeni) kod geçerli olsun
  gerekli "$1" GET "/api/rooms/$2/invites?size=1"
  KOD_DAVET=$(jq -r '.content[0] // empty | select(.revoked | not)
    | select(.expiresAt == null or .expiresAt > ((now + 86400) | todate)) | .code' <<<"$CEVAP")
  if [[ -z "$KOD_DAVET" ]]; then
    gerekli "$1" POST "/api/rooms/$2/invites" "$(jq -cn '{expiresAt: ((now + 30*86400) | todate)}')"
    KOD_DAVET=$(alan .code)
  fi
}
davetle_katil() { # davetle_katil SAHIP ODA AD  (özel oda)
  uye_rolu "$1" "$2" "$3"
  local rol="$ROL"
  davet_kodu "$1" "$2"
  if [[ -z "$rol" ]]; then
    engeli_kaldir "$1" "$2" "$3"
    katil "$3" "$2" "$KOD_DAVET"
  fi
}
# roller SAHIP ODA [AD|AD:MODERATOR]...  odada olması gerekenler; sahip yazılmaz.
# Listede olanın rolü verilene, olmayan başka üyeninki MEMBER'a döner; listede olmayan örnek hesap odadan ayrılır.
roller() {
  local sahip="$1" oda_id="$2" id rol ad istenen; shift 2
  gerekli "$sahip" GET "/api/rooms/$oda_id/members?size=100"
  while IFS=$'\t' read -r id rol ad; do
    case " $* " in
      *" $ad:MODERATOR "*) istenen=MODERATOR ;;
      *" $ad "*) istenen=MEMBER ;;
      *) case "$ad" in
           ayse|mehmet|defne|kaan|burcu) gerekli "$ad" DELETE "/api/rooms/$oda_id/members/$id"; continue ;;
           *) istenen=MEMBER ;;
         esac ;;
    esac
    if [[ "$rol" != "$istenen" ]]; then
      gerekli "$sahip" PATCH "/api/rooms/$oda_id/members/$id" "$(jq -cn --arg r "$istenen" '{role:$r}')"
    fi
  done < <(jq -r '.content[] | select(.role != "OWNER") | [.userId, .role, .username] | @tsv' <<<"$CEVAP")
}
cikar_ve_engelle() { # cikar_ve_engelle SAHIP ODA AD
  local ad="ID_$3"
  if ! engelli_mi "$1" "$2" "$3"; then
    katil "$3" "$2"
    gerekli "$1" DELETE "/api/rooms/$2/members/${!ad}"
    echo "  $3 odadan çıkarıldı ve engellendi"
  fi
}

# --- Oda içeriği --------------------------------------------------------------------------------
# video EKLEYEN ODA YOUTUBE_ID BASLIK SIRA SAHIP  (kimlikler uydurmadır, sunucu YouTube'a bakmaz)
video() {
  local bulunan
  gerekli "$1" GET "/api/rooms/$2/videos"
  bulunan=$(jq -c --arg y "$3" '[.[] | select(.youtubeVideoId == $y)][0] // empty' <<<"$CEVAP")
  if [[ -z "$bulunan" ]]; then
    gerekli "$1" POST "/api/rooms/$2/videos" "$(jq -cn --arg y "$3" --arg t "$4" '{youtubeVideoId:$y,title:$t}')"
    bulunan="$CEVAP"
  fi
  if [[ "$(jq -r .position <<<"$bulunan")" != "$5" || "$(jq -r .title <<<"$bulunan")" != "$4" ]]; then
    gerekli "$6" PATCH "/api/rooms/$2/videos/$(jq -r .id <<<"$bulunan")" \
      "$(jq -cn --arg t "$4" --argjson s "$5" '{title:$t,position:$s}')"
  fi
}
CALISMA_ID=""
calisma() { # calisma SAHIP ODA BASLIK DURUM -> CALISMA_ID  (yalnız bu durumdaki oturum yeniden kullanılır)
  gerekli "$1" GET "/api/study-sessions?roomId=$2&size=100"
  CALISMA_ID=$(jq -r --arg t "$3" --arg d "$4" \
    '[.content[] | select(.title == $t and .status == $d)][0].id // empty' <<<"$CEVAP")
  [[ -n "$CALISMA_ID" ]] && return
  gerekli "$1" POST /api/study-sessions "$(jq -cn --arg t "$3" --argjson r "$2" \
    '{title:$t,roomId:$r,focusMinutes:25,breakMinutes:5,rounds:4}')"
  CALISMA_ID=$(alan .id)
  if [[ "$4" != PLANNED ]]; then
    gerekli "$1" PATCH "/api/study-sessions/$CALISMA_ID" '{"status":"RUNNING"}'
  fi
  if [[ "$4" == FINISHED ]]; then
    gerekli "$1" PATCH "/api/study-sessions/$CALISMA_ID" '{"status":"FINISHED"}'
  fi
}
MULAKAT_ID=""
# mulakat MULAKATCI ADAY ODA KONU KATEGORI GUN DURUM -> MULAKAT_ID  (GUN: bugüne göre gün farkı)
# Yalnız kişileri, kategorisi ve durumu aynı kalmış oturum yeniden kullanılır.
mulakat() {
  local m="ID_$1" a="ID_$2" zaman
  gerekli "$1" GET "/api/interview-sessions?roomId=$3&size=100"
  MULAKAT_ID=$(jq -r --arg k "$4" --arg c "$5" --arg d "$7" --argjson m "${!m}" --argjson a "${!a}" \
    '[.content[] | select(.topic == $k and .category == $c and .status == $d
      and .interviewerId == $m and .candidateId == $a)][0].id // empty' <<<"$CEVAP")
  [[ -n "$MULAKAT_ID" ]] && return
  zaman=$(jq -rn --argjson g "$6" '(now + $g*86400) | todate')
  gerekli "$1" POST /api/interview-sessions "$(jq -cn --argjson o "$3" --argjson m "${!m}" \
    --argjson a "${!a}" --arg k "$4" --arg c "$5" --arg z "$zaman" \
    '{roomId:$o,interviewerId:$m,candidateId:$a,topic:$k,category:$c,scheduledAt:$z}')"
  MULAKAT_ID=$(alan .id)
  if [[ "$7" != SCHEDULED ]]; then
    gerekli "$1" PATCH "/api/interview-sessions/$MULAKAT_ID" "$(jq -cn --arg d "$7" '{status:$d}')"
  fi
}

# --- Veri ---------------------------------------------------------------------------------------
curl -sS -g --noproxy 'localhost,127.0.0.1,::1' -o /dev/null -f "$BASE/actuator/health" \
  || hata "Uygulama yanıt vermiyor: $BASE (önce uygulamayı başlatın)"

echo "Kullanıcılar"
tohum_kullanici ayse "$AYSE_PAROLA"
tohum_kullanici mehmet "$MEHMET_PAROLA"
demo_kullanici defne "Defne Kaya"
demo_kullanici kaan "Kaan Demir"
demo_kullanici burcu "Burcu Şahin"

echo "Odalar ve üyeler"
oda ayse "Demo: Backend Çalışma Grubu" "REST, JPA ve güvenlik tekrarı" STUDY PUBLIC 10; BACKEND=$ODA_ID
oda ayse "Demo: Final Haftası Kampı" "Davetle girilen çalışma odası" STUDY PRIVATE 8; KAMP=$ODA_ID
oda mehmet "Demo: Ders Videoları" "Hafta hafta ders kayıtları" WATCH PUBLIC 20; DERS=$ODA_ID
oda defne "Demo: Film Kulübü" "Yalnız üyelerin gördüğü izleme odası" WATCH PRIVATE 6; FILM=$ODA_ID
oda ayse "Demo: Java Mülakat Provası" "İki kişilik teknik mülakat" INTERVIEW PUBLIC 2; JAVA=$ODA_ID
oda kaan "Demo: Davranışsal Mülakat" "İK sorularına hazırlık" INTERVIEW PUBLIC 2; IK=$ODA_ID
oda kaan "Demo: Sabah Okuma Saati" "Güne okuyarak başlayanlar" STUDY PUBLIC 25; SABAH=$ODA_ID
oda burcu "Demo: Konferans Kayıtları" "Seçme yazılım konuşmaları" WATCH PUBLIC 30; KONFERANS=$ODA_ID

uye_olsun ayse "$BACKEND" mehmet
uye_olsun ayse "$BACKEND" defne
cikar_ve_engelle ayse "$BACKEND" burcu
davetle_katil ayse "$KAMP" defne
# kaan listede koda bakıp katılacak; ayse de "özel odayı göremez" örneği olacak.
uye_olmasin ayse "$KAMP" kaan
engeli_kaldir ayse "$KAMP" kaan
uye_olmasin defne "$FILM" ayse
uye_olsun mehmet "$DERS" ayse
uye_olsun mehmet "$DERS" defne
yalniz_bunlar ayse "$JAVA" ayse mehmet
uye_olsun ayse "$JAVA" mehmet
engeli_kaldir ayse "$JAVA" burcu
yalniz_bunlar kaan "$IK" kaan burcu
uye_olsun kaan "$IK" burcu
# Provada verilen roller ve listede olmayan örnek hesapların üyelikleri geri alınır.
roller ayse "$BACKEND" mehmet:MODERATOR defne
roller ayse "$KAMP" defne
roller mehmet "$DERS" ayse:MODERATOR defne
roller defne "$FILM"
roller ayse "$JAVA" mehmet
roller kaan "$IK" burcu
roller kaan "$SABAH"
roller burcu "$KONFERANS"

echo "Video kuyrukları"
video mehmet "$DERS" "demoDers001" "Hafta 1 - Spring Boot'a giriş" 1 mehmet
video ayse "$DERS" "demoDers002" "Hafta 2 - Bağımlılık enjeksiyonu" 2 mehmet
video defne "$DERS" "demoDers003" "Hafta 3 - JPA ve EntityManager" 3 mehmet
video mehmet "$DERS" "demoDers004" "Hafta 4 - Spring Security" 4 mehmet
video defne "$FILM" "demoFilm001" "Film 1 - Uzay yolculuğu" 1 defne

echo "Çalışma oturumları"
calisma ayse "$BACKEND" "REST tasarım tekrarı" FINISHED
calisma ayse "$BACKEND" "JPA ve transaction soruları" RUNNING
calisma ayse "$BACKEND" "Güvenlik ve JWT" PLANNED; PLANLI_CALISMA=$CALISMA_ID

echo "Mülakat oturumları"
mulakat ayse mehmet "$JAVA" "Spring bean yaşam döngüsü" TECHNICAL 3 SCHEDULED; KOC=$MULAKAT_ID
# Betik günler sonra yeniden çalıştırılırsa gösterilecek planlı mülakat geçmişte kalmasın.
gerekli ayse GET "/api/interview-sessions/$KOC"
if [[ "$(alan '(.scheduledAt[0:19] + "Z") < (now | todate)')" == true ]]; then
  gerekli ayse PATCH "/api/interview-sessions/$KOC" "$(jq -cn '{scheduledAt: ((now + 3*86400) | todate)}')"
fi
mulakat kaan burcu "$IK" "Takım içinde anlaşmazlık" BEHAVIORAL -1 COMPLETED; BITEN=$MULAKAT_ID

cat <<SON

Örnek veri hazır. Parolalar: ayse ve mehmet README'deki örnek kullanıcı parolaları; defne, kaan, burcu: $DEMO_PAROLA

Gösterilecekler (önce POST /api/auth/login ile token alın):
SON
goster() { printf '  %-6s %-5s %s\n               %s\n' "$@"; }
goster burcu  GET   "/api/rooms?q=Demo&size=3&sort=name,asc" \
  "sayfalama ve sıralama"
goster ayse   GET   "/api/rooms/$FILM" \
  "403: özel oda \"Demo: Film Kulübü\""
goster ayse   GET   "/api/rooms/$BACKEND/members" \
  "\"Demo: Backend Çalışma Grubu\", moderatör: mehmet"
goster mehmet GET   "/api/rooms/$BACKEND/bans" \
  "moderatör engelleri görür: burcu"
goster burcu  POST  "/api/rooms/$BACKEND/members" \
  "403: engellenen katılamaz"
goster ayse   GET   "/api/rooms/$KAMP/invites" \
  "davet kodu (\"Demo: Final Haftası Kampı\")"
goster kaan   POST  "/api/rooms/$KAMP/members {\"inviteCode\":\"<kod>\"}" \
  "kodla özel odaya katılma"
goster defne  GET   "/api/rooms/$DERS/videos" \
  "\"Demo: Ders Videoları\" kuyruğu"
goster ayse   GET   "/api/study-sessions?roomId=$BACKEND" \
  "FINISHED, RUNNING, PLANNED"
goster ayse   PATCH "/api/study-sessions/$PLANLI_CALISMA {\"status\":\"RUNNING\"}" \
  "oturumu başlatma"
goster burcu  POST  "/api/rooms/$JAVA/members" \
  "409: mülakat odası iki kişiliktir"
goster ayse   POST  "/api/interview-sessions/$KOC/coach-suggestions {\"level\":\"INTERMEDIATE\"}" \
  "mülakat koçu (Ollama ister)"
goster mehmet POST  "/api/interview-sessions/$KOC/coach-suggestions {\"level\":\"INTERMEDIATE\"}" \
  "403: adaya kapalı"
goster kaan   GET   "/api/interview-sessions/$BITEN" \
  "tamamlanmış davranışsal mülakat"
cat <<SON

Provadan sonra betiği yeniden çalıştırın ve yeni listeyi kullanın (id'ler değişebilir).
API ile geri alınamayanlar:
  - Koçun günlük hakkı: kullanıcı başına UTC gününde 20 öneri.
  - Parolası değiştirilen, silinen ya da devre dışı bırakılan örnek hesap (betik girişte durur).
  - Provada açılan fazladan oda, oturum, video ve davetler silinmez.
SON
