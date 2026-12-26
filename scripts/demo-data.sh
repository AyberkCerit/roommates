#!/usr/bin/env bash
# Gösterim için örnek veri üretir. Her şeyi çalışan uygulamanın REST API'si üzerinden yapar.
# Kullanım: scripts/demo-data.sh   (uygulama dev profiliyle açık olmalı)
# Tekrar çalıştırılabilir. Sondaki listenin istekleri aynı cevabı versin diye bir prova sonrasında
# üyelikleri, rolleri, oda ayarlarını ve video sırasını geri alır; durumu ilerlemiş oturumun yerine
# yenisini açar. Çalışan oturum sürerken (yaklaşık 12 saat), dokunulmamış veride yeni bir şey açmaz; yalnız
# her odadaki bir mesajı aynı içerikle yeniden kaydeder (odanın 30 günlük süresi yeniden başlar). Sonrasında biten oturumun yerine yenisini açar, geçmişte kalan planlı mülakatın tarihini
# ileri alır ve süresi dolan davet kodunun yerine yenisini üretir.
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
# mesaj YAZAN ODA ICERIK  (yazanın aynı içerikli mesajı varsa yenisi yazılmaz)
mesaj() {
  local y="ID_$1"
  gerekli "$1" GET "/api/rooms/$2/messages?size=100"
  if [[ -z "$(jq -r --arg c "$3" --argjson y "${!y}" \
      '.content[] | select(.content == $c and .authorId == $y) | .id' <<<"$CEVAP")" ]]; then
    gerekli "$1" POST "/api/rooms/$2/messages" "$(jq -cn --arg c "$3" '{content:$c}')"
  fi
}
# tazele SAHIP ODA ICERIK  odanın 30 günlük süresi yeniden başlasın: mesaj yazmak da düzenlemek de etkinliktir.
# Sahibin bu mesajı varsa aynı içerikle düzenlenir; yeni kayıt birikmez.
tazele() {
  local y="ID_$1" id
  gerekli "$1" GET "/api/rooms/$2/messages?size=100"
  id=$(jq -r --arg c "$3" --argjson y "${!y}" \
    '[.content[] | select(.content == $c and .authorId == $y)][0].id // empty' <<<"$CEVAP")
  if [[ -z "$id" ]]; then
    gerekli "$1" POST "/api/rooms/$2/messages" "$(jq -cn --arg c "$3" '{content:$c}')"
  else
    gerekli "$1" PATCH "/api/rooms/$2/messages/$id" "$(jq -cn --arg c "$3" '{content:$c}')"
  fi
}
durdur() { # durdur SAHIP ODA  odada çalışan oturum varsa bitirir (bir odada en çok bir oturum çalışır)
  local id
  gerekli "$1" GET "/api/study-sessions?roomId=$2&status=RUNNING&size=100"
  for id in $(jq -r '.content[].id' <<<"$CEVAP"); do
    gerekli "$1" PATCH "/api/study-sessions/$id" '{"status":"FINISHED"}'
  done
}
katilimcilar() { # katilimcilar OTURUM AD...  zaten oturumda olan için sunucu var olan katılımı döndürür
  local oturum="$1" kim; shift
  for kim in "$@"; do
    gerekli "$kim" POST "/api/study-sessions/$oturum/participants"
  done
}
CALISMA_ID=""
# calisma SAHIP ODA BASLIK DURUM [KATILAN...] -> CALISMA_ID
# Yalnız bu durumdaki oturum yeniden kullanılır; bitmiş oturumun katılımcısı da olmalıdır.
calisma() {
  local sahip="$1" oda_id="$2" baslik="$3" durum="$4"; shift 4
  gerekli "$sahip" GET "/api/study-sessions?roomId=$oda_id&size=100"
  CALISMA_ID=$(jq -r --arg t "$baslik" --arg d "$durum" \
    '[.content[] | select(.title == $t and .status == $d)][0].id // empty' <<<"$CEVAP")
  if [[ -n "$CALISMA_ID" && "$durum" == FINISHED && $# -gt 0 ]]; then
    gerekli "$sahip" GET "/api/study-sessions/$CALISMA_ID/participants"
    [[ "$(alan '.participants | length')" == 0 ]] && CALISMA_ID=""
  fi
  if [[ -z "$CALISMA_ID" ]]; then
    [[ "$durum" != PLANNED ]] && durdur "$sahip" "$oda_id"
    # Uzun süreler: çalışan oturum prova ile gösterim arasında kendiliğinden bitmesin (yaklaşık 12 saat).
    gerekli "$sahip" POST /api/study-sessions "$(jq -cn --arg t "$baslik" --argjson r "$oda_id" \
      '{title:$t,roomId:$r,focusMinutes:50,breakMinutes:10,rounds:12}')"
    CALISMA_ID=$(alan .id)
    if [[ "$durum" != PLANNED ]]; then
      gerekli "$sahip" PATCH "/api/study-sessions/$CALISMA_ID" '{"status":"RUNNING"}'
    fi
    if [[ "$durum" == FINISHED ]]; then
      katilimcilar "$CALISMA_ID" "$@"
      gerekli "$sahip" PATCH "/api/study-sessions/$CALISMA_ID" '{"status":"FINISHED"}'
      return
    fi
  fi
  if [[ "$durum" != FINISHED ]]; then
    katilimcilar "$CALISMA_ID" "$@"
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
  # Turu o turun mülakatçısı ilerletir: ilk turda mülakatçı, ikinci turda aday.
  local yol="/api/interview-sessions/$MULAKAT_ID"
  [[ "$7" == SCHEDULED ]] && return
  gerekli "$1" PATCH "$yol" '{"status":"ROUND_1"}'
  [[ "$7" == ROUND_1 ]] && return
  gerekli "$1" PATCH "$yol" '{"status":"ROUND_2"}'
  [[ "$7" == ROUND_2 ]] && return
  gerekli "$2" PATCH "$yol" '{"status":"COMPLETED"}'
}
GERI_BILDIRIM_ID=""
# geri_bildirim YAZAN OTURUM TEKNIK ILETISIM PROBLEM YORUM  (yazan daha önce bıraktıysa dokunulmaz)
geri_bildirim() {
  local y="ID_$1"
  gerekli "$1" GET "/api/interview-sessions/$2/feedback"
  GERI_BILDIRIM_ID=$(jq -r --argjson y "${!y}" '[.[] | select(.authorId == $y)][0].id // empty' <<<"$CEVAP")
  [[ -n "$GERI_BILDIRIM_ID" ]] && return
  gerekli "$1" POST "/api/interview-sessions/$2/feedback" "$(jq -cn --argjson t "$3" --argjson i "$4" \
    --argjson p "$5" --arg c "$6" '{technical:$t,communication:$i,problemSolving:$p,comment:$c}')"
  GERI_BILDIRIM_ID=$(alan .id)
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
gerekli mehmet GET "/api/rooms/$DERS/videos"
DERS_VIDEO=$(alan '.[0].id')

echo "Sohbet"
mesaj ayse "$BACKEND" "Selam, bu akşam JPA tekrarı yapalım mı?"
mesaj mehmet "$BACKEND" "Olur. Transaction sorularını ben hazırlarım."
mesaj defne "$BACKEND" "Ben de katılıyorum."
# Bütün demo odaları her çalıştırmada etkin sayılır; yoksa dokunulmayan oda 30 gün sonra silinir.
tazele ayse "$BACKEND" "Selam, bu akşam JPA tekrarı yapalım mı?"
tazele ayse "$KAMP" "Final haftası programını burada toplayalım."
tazele mehmet "$DERS" "Yeni ders kaydı kuyrukta."
tazele defne "$FILM" "Bu haftanın filmi kuyrukta."
tazele ayse "$JAVA" "Prova öncesi konuyu gözden geçir."
tazele kaan "$IK" "Örnek bir olay hazırlayıp gel."
tazele kaan "$SABAH" "Günaydın, herkes kitabını alsın."
tazele burcu "$KONFERANS" "Önerdiğiniz konuşmaları buraya yazın."

echo "Çalışma oturumları"
# Sıra önemlidir: bir kullanıcı aynı anda tek oturumdadır, yeni oturuma katılınca eskisinden ayrılır.
calisma ayse "$BACKEND" "REST tasarım tekrarı" FINISHED ayse mehmet defne
calisma ayse "$BACKEND" "JPA ve transaction soruları" RUNNING mehmet; CALISAN=$CALISMA_ID
calisma ayse "$BACKEND" "Güvenlik ve JWT" PLANNED; BEKLEYEN=$CALISMA_ID
# Özel odada başlatılmaya hazır oturum; provada başlatıldıysa biter ve yenisi açılır.
durdur ayse "$KAMP"
calisma ayse "$KAMP" "Final öncesi tekrar" PLANNED ayse defne; PLANLI_CALISMA=$CALISMA_ID

echo "Mülakat oturumları"
mulakat ayse mehmet "$JAVA" "Spring bean yaşam döngüsü" TECHNICAL 3 SCHEDULED; KOC=$MULAKAT_ID
# Betik günler sonra yeniden çalıştırılırsa gösterilecek planlı mülakat geçmişte kalmasın.
gerekli ayse GET "/api/interview-sessions/$KOC"
if [[ "$(alan '(.scheduledAt[0:19] + "Z") < (now | todate)')" == true ]]; then
  gerekli ayse PATCH "/api/interview-sessions/$KOC" "$(jq -cn '{scheduledAt: ((now + 3*86400) | todate)}')"
fi
mulakat ayse mehmet "$JAVA" "Java koleksiyonları" TECHNICAL -1 ROUND_2; TUR2=$MULAKAT_ID
mulakat kaan burcu "$IK" "Takım içinde anlaşmazlık" BEHAVIORAL -1 COMPLETED; BITEN=$MULAKAT_ID
geri_bildirim kaan "$BITEN" 4 5 4 "Örneklerin somuttu, sonucu da anlattın."
geri_bildirim burcu "$BITEN" 5 4 4 "Sorular açıktı, düşünmem için zaman verdin."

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
goster mehmet GET   "/api/rooms/$BACKEND/messages" \
  "sohbet, en yeni önce"
goster ayse   GET   "/api/study-sessions?roomId=$BACKEND" \
  "FINISHED, RUNNING, PLANNED"
goster ayse   GET   "/api/study-sessions/$CALISAN/participants" \
  "ortak evre, kalan süre ve katılımcılar"
goster ayse   PATCH "/api/study-sessions/$BEKLEYEN {\"status\":\"RUNNING\"}" \
  "409: odada zaten çalışan oturum var"
goster defne  GET   "/api/study-sessions/$PLANLI_CALISMA/participants" \
  "başlamaya hazır oturum (\"Demo: Final Haftası Kampı\")"
goster ayse   PATCH "/api/study-sessions/$PLANLI_CALISMA {\"status\":\"RUNNING\"}" \
  "oturumu başlatma"
goster burcu  POST  "/api/rooms/$JAVA/members" \
  "409: mülakat odası iki kişiliktir"
goster ayse   POST  "/api/interview-sessions/$KOC/coach-suggestions {\"level\":\"INTERMEDIATE\"}" \
  "mülakat koçu (Ollama ister)"
goster mehmet POST  "/api/interview-sessions/$KOC/coach-suggestions {\"level\":\"INTERMEDIATE\"}" \
  "403: adaya kapalı"
goster ayse   PATCH "/api/interview-sessions/$TUR2 {\"status\":\"COMPLETED\"}" \
  "403: ikinci turu yalnız mehmet bitirir"
goster mehmet PATCH "/api/interview-sessions/$TUR2 {\"status\":\"COMPLETED\"}" \
  "ikinci turdaki mülakatı tamamlama"
goster kaan   GET   "/api/interview-sessions/$BITEN" \
  "tamamlanmış iki turlu mülakat"
goster kaan   GET   "/api/interview-sessions/$BITEN/feedback" \
  "karşılıklı geri bildirim"
goster ayse   GET   "/api/interview-sessions/$BITEN/feedback" \
  "403: üçüncü kişi göremez"
goster burcu  GET   "/api/me/history" \
  "geçmiş: mülakat, geri bildirim"
goster mehmet GET   "/api/me/history" \
  "geçmiş: katıldığı çalışma oturumları"
cat <<SON

Provadan sonra betiği yeniden çalıştırın ve yeni listeyi kullanın (id'ler değişebilir).
API ile geri alınamayanlar:
  - Koçun günlük hakkı: kullanıcı başına UTC gününde 20 öneri.
  - Parolası değiştirilen, silinen ya da devre dışı bırakılan örnek hesap (betik girişte durur).
  - Provada açılan fazladan oda, oturum, video, mesaj ve davetler silinmez.
  - Çalışma geçmişi birikir; bitmiş çalışma oturumu ve tamamlanmış mülakat silinmez.
Her çalıştırma sekiz demo odasının 30 günlük süresini yeniden başlatır. 30 gün etkinlik görmeyen oda gece
silinir; gösterime kadar 30 günden uzun süre varsa betiği arada yeniden çalıştırın.
SON

# Canlı olaylar: README, "Gerçek zamanlı kısmı gösterme".
ONEK=""
[[ "$BASE" != http://localhost:8080 ]] && ONEK="BASE_URL=$BASE "
cat <<SON

Gerçek zamanlı kısmı gösterme (Node.js 22+; iki terminal, depo kök dizininde; "Demo: Ders Videoları" odası $DERS)
  1. Terminal 1:  ${ONEK}node scripts/watch-room.mjs defne $DERS
  2. Terminal 2:  ${ONEK}node scripts/watch-room.mjs mehmet $DERS --load $DERS_VIDEO
     Terminal 1'de mehmet çevrimiçi görünür; video baştan ve duraklatılmış yüklenir.
  3. Terminal 2'de Ctrl+C, sonra:  ${ONEK}node scripts/watch-room.mjs mehmet $DERS --play
     Terminal 1'de mehmet çevrimdışı ve yeniden çevrimiçi olur, video oynar, konum 10 saniyede bir yazılır.
  4. Postman: "00 Giriş" içinden "Ayşe giriş yapar" isteğini gönderin. Koleksiyona sağ tık, "Add request";
     POST {{baseUrl}}/api/rooms/$DERS/messages, Body > raw > JSON: {"content":"Merhaba!"}  ve Send.
     İki terminalde de MESSAGE_CREATED satırı belirir.
  5. Bitince iki terminalde de Ctrl+C.
SON
