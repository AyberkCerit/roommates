#!/usr/bin/env python3
"""Ölçüm sırasında yaklaşık 5 saniyede bir kaynak kullanımını CSV olarak yazar (yalnız Linux).

Kullanım: python3 perf/sample.py <uygulamanın pid'i> > ornek.csv     (Ctrl+C ile durur)
app_cpu, mysql_cpu, k6_cpu: bir çekirdeğin yüzdesi. makine_cpu: bütün makinenin yüzdesi. RSS, swap, heap: MB.
k6_cpu yalnız k6 konteynerine --name roommates-perf-k6 verilmişse dolar.
"""
import os
import subprocess
import sys
import time

pid = sys.argv[1]
hz = os.sysconf('SC_CLK_TCK')


def calistir(*komut):
    return subprocess.run(komut, capture_output=True, text=True).stdout.splitlines()


def surec_tik():
    with open(f'/proc/{pid}/stat') as f:
        alanlar = f.read().rsplit(')', 1)[1].split()
    return int(alanlar[11]) + int(alanlar[12])


def makine_tik():
    with open('/proc/stat') as f:
        v = [int(x) for x in f.readline().split()[1:9]]
    return sum(v), v[3] + v[4]  # toplam, boşta


def bellek(ad):
    with open(f'/proc/{pid}/status') as f:
        return next(int(s.split()[1]) for s in f if s.startswith(ad)) / 1024


zaman, surec, makine = time.time(), surec_tik(), makine_tik()
print('saat,app_cpu,app_rss_mb,app_swap_mb,heap_mb,mysql_cpu,k6_cpu,makine_cpu', flush=True)
while True:
    time.sleep(3)  # docker stats ile birlikte aralık yaklaşık 5 saniye olur
    konteyner = dict(s.split() for s in calistir('docker', 'stats', '--no-stream', '--format',
                                                 '{{.Name}} {{.CPUPerc}}'))
    basliklar, degerler = (s.split() for s in calistir('jstat', '-gc', pid)[:2])
    gc = dict(zip(basliklar, degerler))
    heap = sum(float(gc[x]) for x in ('S0U', 'S1U', 'EU', 'OU')) / 1024
    yeni_zaman, yeni_surec, yeni_makine = time.time(), surec_tik(), makine_tik()
    app = 100 * (yeni_surec - surec) / hz / (yeni_zaman - zaman)
    dolu = 100 * (1 - (yeni_makine[1] - makine[1]) / (yeni_makine[0] - makine[0]))
    print(f"{time.strftime('%T')},{app:.0f},{bellek('VmRSS'):.0f},{bellek('VmSwap'):.0f},{heap:.0f},"
          f"{konteyner.get('roommates-perf-mysql', '-').rstrip('%')},"
          f"{konteyner.get('roommates-perf-k6', '-').rstrip('%')},{dolu:.0f}", flush=True)
    zaman, surec, makine = yeni_zaman, yeni_surec, yeni_makine
