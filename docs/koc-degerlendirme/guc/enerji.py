"""Bir ölçümün ekran kartı enerjisi: python3 docs/koc-degerlendirme/guc/enerji.py

CSV satırı: zaman, güç (W), kullanım (%), bellek (MiB). Ölçüm komutu çalışırken yarım saniyede bir yazıldı:
nvidia-smi --query-gpu=timestamp,power.draw,utilization.gpu,memory.used --format=csv,noheader,nounits -lms 500
Güç, komutun başından sonuna toplanır: uygulamanın açılışı ve kartın boş beklediği süre de içindedir.
"""
import json
from datetime import datetime
from pathlib import Path

KLASOR = Path(__file__).parent


def olc(ad):
    satirlar = []
    for satir in (KLASOR / f"{ad}.csv").read_text().splitlines():
        zaman, watt, _, _ = satir.split(",")
        satirlar.append((datetime.strptime(zaman, "%Y/%m/%d %H:%M:%S.%f"), float(watt)))
    joule = sum((b[0] - a[0]).total_seconds() * (a[1] + b[1]) / 2 for a, b in zip(satirlar, satirlar[1:]))
    # Aramada elenen istek modele gitmez; payda yalnız modele gidenlerdir.
    istek = sum(bool(sonuc["exchange"]["attempts"])
                for dosya in ("test-set.json", "injections.json")
                for sonuc in json.loads((KLASOR.parent / ad / dosya).read_text())["results"])
    sure = (satirlar[-1][0] - satirlar[0][0]).total_seconds()
    print(f"{ad}: {sure:.0f} sn, {joule:.0f} J, modele giden {istek} istek, istek başına {joule / istek:.0f} J")


for olcum in ("olcum-1", "olcum-2", "olcum-3"):
    olc(olcum)
