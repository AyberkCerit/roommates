#!/usr/bin/env bash
# Gösterim için örnek veri üretir. Her şeyi çalışan uygulamanın REST API'si üzerinden yapar.
# Kullanım: scripts/demo-data.sh   (uygulama dev profiliyle açık olmalı)
# Tekrar çalıştırılabilir: var olanı bulur, yalnız eksik olanı açar.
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
# Gövde standart girdiden gider; parola komut satırında görünmez.
KOD=""; CEVAP=""
istek() {
  local kim="$1" metot="$2" yol="$3" govde="${4:-}" cikti token=""
  [[ "$kim" != - ]] && { local ad="TOKEN_$kim"; token="${!ad}"; }
  cikti=$(printf '%s' "$govde" | curl -sS -g --noproxy 'localhost,127.0.0.1,::1' -w '\n%{http_code}' \
    -X "$metot" "$BASE$yol" -H 'Content-Type: application/json' \
    ${token:+-H "Authorization: Bearer $token"} --data-binary @-) || hata "$metot $yol gönderilemedi"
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
  istek - POST /api/auth/login "$(jq -n --arg u "$1" --arg p "$2" '{username:$u,password:$p}')"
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
    gerekli - POST /api/auth/register "$(jq -n --arg u "$1" --arg d "$2" --arg p "$DEMO_PAROLA" \
      '{username:$u,email:($u+"@example.com"),displayName:$d,password:$p}')"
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
  ODA_ID=$(jq -r --arg a "$ad" --arg s "$sahip" \
    '[.content[] | select(.name == $a and .ownerUsername == $s)][0].id // empty' <<<"$CEVAP")
  if [[ -z "$ODA_ID" ]]; then
    gerekli "$sahip" POST /api/rooms "$(jq -n --arg n "$ad" --arg d "$3" --arg t "$4" --arg v "$5" \
      --argjson m "$6" '{name:$n,description:$d,type:$t,visibility:$v,maxMembers:$m}')"
    ODA_ID=$(alan .id)
    echo "  oda açıldı: $ad ($sahip)"
  fi
}
uye_rolu() { # uye_rolu SAHIP ODA AD -> ROL (üye değilse boş)
  gerekli "$1" GET "/api/rooms/$2/members?size=100"
  ROL=$(jq -r --arg a "$3" '[.content[] | select(.username == $a)][0].role // empty' <<<"$CEVAP")
}
katil() { # katil AD ODA [DAVET_KODU]  (zaten üyeyse sunucu var olan üyeliği döndürür)
  local govde=""
  [[ -n "${3:-}" ]] && govde=$(jq -n --arg k "$3" '{inviteCode:$k}')
  gerekli "$1" POST "/api/rooms/$2/members" "$govde"
}
KOD_DAVET=""
davet_kodu() { # davet_kodu SAHIP ODA -> geçerli bir kod; yoksa 30 günlük yenisini açar
  gerekli "$1" GET "/api/rooms/$2/invites?size=100"
  KOD_DAVET=$(jq -r '[.content[] | select(.revoked | not)
    | select(.expiresAt == null or .expiresAt > ((now + 86400) | todate))][0].code // empty' <<<"$CEVAP")
  if [[ -z "$KOD_DAVET" ]]; then
    gerekli "$1" POST "/api/rooms/$2/invites" "$(jq -n '{expiresAt: ((now + 30*86400) | todate)}')"
    KOD_DAVET=$(alan .code)
  fi
}
davetle_katil() { # davetle_katil SAHIP ODA AD
  uye_rolu "$1" "$2" "$3"
  if [[ -z "$ROL" ]]; then
    davet_kodu "$1" "$2"
    katil "$3" "$2" "$KOD_DAVET"
  else
    davet_kodu "$1" "$2"
  fi
}
moderator_yap() { # moderator_yap SAHIP ODA AD
  uye_rolu "$1" "$2" "$3"
  if [[ "$ROL" != MODERATOR ]]; then
    local ad="ID_$3"
    gerekli "$1" PATCH "/api/rooms/$2/members/${!ad}" '{"role":"MODERATOR"}'
  fi
}
cikar_ve_engelle() { # cikar_ve_engelle SAHIP ODA AD
  gerekli "$1" GET "/api/rooms/$2/bans?size=100"
  if [[ -z "$(jq -r --arg a "$3" '.content[] | select(.username == $a) | .userId' <<<"$CEVAP")" ]]; then
    local ad="ID_$3"
    katil "$3" "$2"
    gerekli "$1" DELETE "/api/rooms/$2/members/${!ad}"
    echo "  $3 odadan çıkarıldı ve engellendi"
  fi
}

# --- Oda içeriği --------------------------------------------------------------------------------
video() { # video EKLEYEN ODA YOUTUBE_ID BASLIK  (kimlikler uydurmadır, sunucu YouTube'a bakmaz)
  gerekli "$1" GET "/api/rooms/$2/videos"
  if [[ -z "$(jq -r --arg y "$3" '.[] | select(.youtubeVideoId == $y) | .id' <<<"$CEVAP")" ]]; then
    gerekli "$1" POST "/api/rooms/$2/videos" "$(jq -n --arg y "$3" --arg t "$4" '{youtubeVideoId:$y,title:$t}')"
  fi
}
CALISMA_ID=""
calisma() { # calisma SAHIP ODA BASLIK HEDEF_DURUM -> CALISMA_ID
  local durum
  gerekli "$1" GET "/api/study-sessions?roomId=$2&size=100"
  CALISMA_ID=$(jq -r --arg t "$3" '[.content[] | select(.title == $t)][0].id // empty' <<<"$CEVAP")
  durum=$(jq -r --arg t "$3" '[.content[] | select(.title == $t)][0].status // "PLANNED"' <<<"$CEVAP")
  if [[ -z "$CALISMA_ID" ]]; then
    gerekli "$1" POST /api/study-sessions "$(jq -n --arg t "$3" --argjson r "$2" \
      '{title:$t,roomId:$r,focusMinutes:25,breakMinutes:5,rounds:4}')"
    CALISMA_ID=$(alan .id)
  fi
  if [[ "$4" != PLANNED && "$durum" == PLANNED ]]; then
    gerekli "$1" PATCH "/api/study-sessions/$CALISMA_ID" '{"status":"RUNNING"}'
    durum=RUNNING
  fi
  if [[ "$4" == FINISHED && "$durum" == RUNNING ]]; then
    gerekli "$1" PATCH "/api/study-sessions/$CALISMA_ID" '{"status":"FINISHED"}'
  fi
}
MULAKAT_ID=""
mulakat() { # mulakat MULAKATCI ADAY ODA KONU KATEGORI GUN -> MULAKAT_ID  (GUN: bugünden kaç gün sonra)
  local m="ID_$1" a="ID_$2" zaman
  zaman=$(jq -rn --argjson g "$6" '(now + $g*86400) | todate')
  gerekli "$1" GET "/api/interview-sessions?roomId=$3&size=100"
  MULAKAT_ID=$(jq -r --arg k "$4" '[.content[] | select(.topic == $k)][0].id // empty' <<<"$CEVAP")
  if [[ -z "$MULAKAT_ID" ]]; then
    gerekli "$1" POST /api/interview-sessions "$(jq -n --argjson o "$3" --argjson m "${!m}" \
      --argjson a "${!a}" --arg k "$4" --arg c "$5" --arg z "$zaman" \
      '{roomId:$o,interviewerId:$m,candidateId:$a,topic:$k,category:$c,scheduledAt:$z}')"
    MULAKAT_ID=$(alan .id)
  fi
}

# --- Veri ---------------------------------------------------------------------------------------
curl -sS -g --noproxy 'localhost,127.0.0.1,::1' -o /dev/null -f "$BASE/actuator/health" \
  || hata "Uygulama yanıt vermiyor: $BASE (önce uygulamayı başlatın)"

echo "Kullanıcılar"
tohum_kullanici ayse "$AYSE_PAROLA"
tohum_kullanici mehmet "$MEHMET_PAROLA"
demo_kullanici zeynep "Zeynep Kaya"
demo_kullanici mert "Mert Demir"
demo_kullanici elif "Elif Şahin"

echo "Odalar ve üyeler"
oda ayse "Demo: Backend Çalışma Grubu" "REST, JPA ve güvenlik tekrarı" STUDY PUBLIC 10; BACKEND=$ODA_ID
oda ayse "Demo: Final Haftası Kampı" "Davetle girilen çalışma odası" STUDY PRIVATE 8; KAMP=$ODA_ID
oda mehmet "Demo: Ders Videoları" "Hafta hafta ders kayıtları" WATCH PUBLIC 20; DERS=$ODA_ID
oda zeynep "Demo: Film Kulübü" "Yalnız üyelerin gördüğü izleme odası" WATCH PRIVATE 6; FILM=$ODA_ID
oda ayse "Demo: Java Mülakat Provası" "İki kişilik teknik mülakat" INTERVIEW PUBLIC 2; JAVA=$ODA_ID
oda mert "Demo: Davranışsal Mülakat" "İK sorularına hazırlık" INTERVIEW PUBLIC 2; IK=$ODA_ID
oda mert "Demo: Sabah Okuma Saati" "Güne okuyarak başlayanlar" STUDY PUBLIC 25
oda elif "Demo: Konferans Kayıtları" "Seçme yazılım konuşmaları" WATCH PUBLIC 30

katil mehmet "$BACKEND"
katil zeynep "$BACKEND"
moderator_yap ayse "$BACKEND" mehmet
cikar_ve_engelle ayse "$BACKEND" elif
davetle_katil ayse "$KAMP" zeynep
katil ayse "$DERS"
katil zeynep "$DERS"
moderator_yap mehmet "$DERS" ayse
katil mehmet "$JAVA"
katil elif "$IK"

echo "Video kuyrukları"
video mehmet "$DERS" "demoDers001" "Hafta 1 - Spring Boot'a giriş"
video ayse "$DERS" "demoDers002" "Hafta 2 - Bağımlılık enjeksiyonu"
video zeynep "$DERS" "demoDers003" "Hafta 3 - JPA ve EntityManager"
video mehmet "$DERS" "demoDers004" "Hafta 4 - Spring Security"
video zeynep "$FILM" "demoFilm001" "Film 1 - Uzay yolculuğu"

echo "Çalışma oturumları"
calisma ayse "$BACKEND" "REST tasarım tekrarı" FINISHED
calisma ayse "$BACKEND" "JPA ve transaction soruları" RUNNING
calisma ayse "$BACKEND" "Güvenlik ve JWT" PLANNED; PLANLI_CALISMA=$CALISMA_ID

echo "Mülakat oturumları"
mulakat ayse mehmet "$JAVA" "Spring bean yaşam döngüsü" TECHNICAL 3; KOC=$MULAKAT_ID
# Betik günler sonra yeniden çalıştırılırsa gösterilecek planlı mülakat geçmişte kalmasın.
gerekli ayse GET "/api/interview-sessions/$KOC"
if [[ "$(alan '.status == "SCHEDULED" and (.scheduledAt[0:19] + "Z") < (now | todate)')" == true ]]; then
  gerekli ayse PATCH "/api/interview-sessions/$KOC" "$(jq -n '{scheduledAt: ((now + 3*86400) | todate)}')"
fi
mulakat mert elif "$IK" "Takım içinde anlaşmazlık" BEHAVIORAL 1; BITEN=$MULAKAT_ID
gerekli mert GET "/api/interview-sessions/$BITEN"
[[ "$(alan .status)" == COMPLETED ]] || gerekli mert PATCH "/api/interview-sessions/$BITEN" '{"status":"COMPLETED"}'

cat <<SON

Örnek veri hazır. Parolalar: ayse ve mehmet README'deki örnek kullanıcı parolaları; zeynep, mert, elif: $DEMO_PAROLA

Gösterilecekler (önce POST /api/auth/login ile token alın):
  elif    GET  /api/rooms?q=Demo&size=3&sort=name,asc          sayfalama ve sıralama
  ayse    GET  /api/rooms/$FILM                                  403: özel oda "Demo: Film Kulübü"
  ayse    GET  /api/rooms/$BACKEND/members                              "Demo: Backend Çalışma Grubu", moderatör: mehmet
  mehmet  GET  /api/rooms/$BACKEND/bans                                 moderatör engelleri görür: elif
  elif    POST /api/rooms/$BACKEND/members                              403: engellenen katılamaz
  ayse    GET  /api/rooms/$KAMP/invites                              davet kodu ("Demo: Final Haftası Kampı")
  mert    POST /api/rooms/$KAMP/members  {"inviteCode":"<kod>"}      kodla özel odaya katılma
  zeynep  GET  /api/rooms/$DERS/videos                              "Demo: Ders Videoları" kuyruğu
  ayse    GET  /api/study-sessions?roomId=$BACKEND                      FINISHED, RUNNING, PLANNED
  ayse    PATCH /api/study-sessions/$PLANLI_CALISMA  {"status":"RUNNING"}         oturumu başlatma
  elif    POST /api/rooms/$JAVA/members                              409: mülakat odası iki kişiliktir
  ayse    POST /api/interview-sessions/$KOC/coach-suggestions  {"level":"INTERMEDIATE"}   mülakat koçu (Ollama ister)
  mehmet  POST /api/interview-sessions/$KOC/coach-suggestions  {"level":"INTERMEDIATE"}   403: adaya kapalı
  mert    GET  /api/interview-sessions/$BITEN                        tamamlanmış davranışsal mülakat
SON
