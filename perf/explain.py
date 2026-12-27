#!/usr/bin/env python3
"""Uçların uygulamadan gerçekten gönderilen SELECT'lerini yakalar ve EXPLAIN ANALYZE ile sıcak sürelerini ölçer.

Kullanım (docs/performans.md'deki veritabanı ve uygulama açıkken): python3 perf/explain.py > sorgu-planlari.txt
Her uç bir kez çağrılır, gönderilen ifadeler MySQL genel günlüğünden alınır (yalnız ölçüm veritabanında).
Her SELECT önce bir kez, sonra TEKRAR kez çalıştırılır; verilen süreler bu TEKRAR koşunun ortanca ve aralığıdır.
INSERT ve UPDATE EXPLAIN ANALYZE ile ölçülemez; süreleri koşunun ifade istatistiklerindedir.
"""
import json
import re
import statistics
import subprocess
import urllib.request

ADRES = 'http://localhost:8077'
TEKRAR = 20
MYSQL = ['docker', 'exec', '-i', 'roommates-perf-mysql', 'mysql', '--default-character-set=utf8mb4', '-uroot',
         '-pperfroot', '-N', '-r', 'roommates_perf']


def sql(metin):
    return subprocess.run(MYSQL, input=metin, capture_output=True, text=True, check=True).stdout


def istek(yol, token=None, govde=None):
    basliklar = {'Content-Type': 'application/json'}
    if token:
        basliklar['Authorization'] = f'Bearer {token}'
    veri = json.dumps(govde).encode() if govde else None
    with urllib.request.urlopen(urllib.request.Request(ADRES + yol, veri, basliklar)) as cevap:
        return json.load(cevap)


# Yük testindeki gibi: iki geçmiş listesi dolu olan ilk kullanıcı ve üyesi olduğu bir oda.
for k in range(1, 1001):
    token = istek('/api/auth/login', govde={'username': f'perf{k:04}', 'password': 'Perf.2026!'})['accessToken']
    gecmis = istek('/api/me/history', token)
    if gecmis['interviews']['totalElements'] and gecmis['studySessions']['totalElements']:
        break
oda = next(o['id'] for o in istek('/api/rooms?size=100', token)['content'] if o['myRole'] and o['type'] != 'INTERVIEW')

UCLAR = [
    ('GET /api/rooms', '/api/rooms', None),
    ('GET /api/rooms?q=java', '/api/rooms?q=java', None),
    ('GET /api/me/history', '/api/me/history', None),
    (f'GET /api/rooms/{oda}/messages?page=9', f'/api/rooms/{oda}/messages?page=9', None),
    (f'POST /api/rooms/{oda}/messages', f'/api/rooms/{oda}/messages', {'content': 'sorgu planı mesajı'}),
]

sql("SET GLOBAL log_output = 'TABLE'")
for ad, yol, govde in UCLAR:
    sql('TRUNCATE mysql.general_log; SET GLOBAL general_log = ON')
    try:
        istek(yol, token, govde)
    finally:
        sql('SET GLOBAL general_log = OFF')
    gunluk = sql("SELECT CONVERT(argument USING utf8mb4) FROM mysql.general_log "
                 "WHERE command_type = 'Query' ORDER BY event_time").splitlines()
    print(f'\n=== {ad}')
    for ifade in gunluk:
        # Her istekte yinelenen token sahibi sorgusu ile mysql istemcisinin kendi sorgusu atlanır.
        if not ifade.lower().startswith('select') or 'join user_roles' in ifade or '@@version_comment' in ifade:
            continue
        cikti = sql(f'EXPLAIN ANALYZE {ifade};\n' * (TEKRAR + 1))
        planlar = [p for p in re.split(r'(?m)^(?=-> )', cikti) if p.strip()]
        sureler = [float(re.search(r'actual time=[\d.e+-]+\.\.([\d.e+-]+)', p).group(1)) for p in planlar[1:]]
        print(f'\n{ifade}\n-- {TEKRAR} sıcak koşu: ortanca {statistics.median(sureler):.3g} ms, '
              f'en az {min(sureler):.3g}, en çok {max(sureler):.3g}\n{planlar[-1].rstrip()}')
