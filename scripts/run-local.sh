#!/usr/bin/env bash
# .env.local içindeki değişkenleri okuyup uygulamayı (profil verilmemişse dev ile) başlatır.
cd "$(dirname "$0")/.." || exit 1
set -a
# Windows Not Defteri CRLF kaydederse parolanın sonundaki \r silinir.
# macOS'taki bash 3.2 "source <(...)" satırını sessizce atlar; eval her sürümde çalışır.
[[ -f .env.local ]] && eval "$(tr -d '\r' < .env.local)"
set +a
# Profil verilmemişse geliştirme profili: örnek kullanıcılar ve Swagger açık.
export SPRING_PROFILES_ACTIVE="${SPRING_PROFILES_ACTIVE:-dev}"
exec ./mvnw spring-boot:run
