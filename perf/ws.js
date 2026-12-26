// PRF-03 ve PRF-04: bir odada eşzamanlı WebSocket bağlantıları; REST ile yazılan mesajın her aboneye ulaşma süresi.
// perf/seed.sql verisi gerekir (oda 1: 50 üye). Çalıştırma ve sonuçlar: docs/performans.md.
// CONNECTIONS (50) bağlantı üyelere sırayla dağıtılır: 100 verilirse her üye iki bağlantı açar.
// WRITERS (5) üye saniyede birer mesaj yazar, MESSAGES (60) kez.
import http from 'k6/http';
import ws from 'k6/ws';
import { check, fail, sleep } from 'k6';
import { Counter, Trend } from 'k6/metrics';

const ADRES = __ENV.BASE_URL || 'http://localhost:8077';
const PAROLA = 'Perf.2026!';
const ODA = 1;
const UYE = 50;
const BAGLANTI = Number(__ENV.CONNECTIONS || 50);
const YAZAR = Number(__ENV.WRITERS || 5);
const MESAJ = Number(__ENV.MESSAGES || 60);
const BEKLENEN = YAZAR * MESAJ;
const YAZMA_BASLANGICI = 10; // sn; bu sürede bütün aboneler hazır olmalı
const DINLEME = YAZMA_BASLANGICI + MESAJ + 10; // sn; abonenin açık kaldığı süre

// Teslim süresi iki yerden ölçülür: REST isteğinin gönderildiği an (mesajın içine yazılır) ve olayın "at" alanı.
// Yazan da okuyan da aynı makinedeki aynı saati kullanır; çözünürlük 1 ms'dir.
const istekten = new Trend('teslim_istekten', true);
const olaydan = new Trend('teslim_olaydan', true);
const hazirSayisi = new Counter('hazir_abone');
const teslim = new Counter('teslim');
const yazilan = new Counter('yazilan');

export const options = {
  scenarios: {
    aboneler: { executor: 'per-vu-iterations', vus: BAGLANTI, iterations: 1, exec: 'abone',
      maxDuration: `${DINLEME + 30}s` },
    yazarlar: { executor: 'per-vu-iterations', vus: YAZAR, iterations: MESAJ, exec: 'yazar',
      startTime: `${YAZMA_BASLANGICI}s` },
  },
  thresholds: {
    teslim_istekten: ['p(95)<500', 'p(99)<500', 'max<500'],
    teslim_olaydan: ['p(95)<500', 'p(99)<500', 'max<500'],
    hazir_abone: [`count==${BAGLANTI}`],
    yazilan: [`count==${BEKLENEN}`],
    teslim: [`count==${BEKLENEN * BAGLANTI}`],
    checks: ['rate==1'],
  },
  setupTimeout: '1m',
  summaryTrendStats: ['count', 'med', 'p(95)', 'p(99)', 'max'],
};

const json = { 'Content-Type': 'application/json' };

export function setup() {
  // Oda 1'in j'inci üyesi: seed.sql'deki aritmetik.
  const tokenlar = [];
  for (let j = 0; j < UYE; j++) {
    const username = `perf${String(1 + ((ODA * 7 + j * 131) % 1000)).padStart(4, '0')}`;
    const giris = http.post(`${ADRES}/api/auth/login`, JSON.stringify({ username, password: PAROLA }),
      { headers: json });
    if (giris.status !== 200) fail(`giriş yapılamadı: ${username} ${giris.status} ${giris.body}`);
    tokenlar.push(giris.json('accessToken'));
  }
  return { tokenlar };
}

export function abone({ tokenlar }) {
  const token = tokenlar[(__VU - 1) % tokenlar.length];
  const gorulen = new Set();
  let hazir = false;
  let kapatildi = false;
  const cevap = ws.connect(`${ADRES.replace(/^http/, 'ws')}/ws`, {}, (soket) => {
    const gonder = (komut, basliklar) => soket.send(
      [komut, ...Object.entries(basliklar).map(([ad, deger]) => `${ad}:${deger}`), '', ''].join('\n') + '\0');
    soket.on('open', () => gonder('CONNECT', { 'accept-version': '1.2', host: 'localhost',
      'heart-beat': '10000,10000', Authorization: `Bearer ${token}` }));
    soket.on('message', (veri) => {
      const an = Date.now();
      const kare = veri.replace(/^[\r\n]+/, '');
      if (!kare) return; // sunucunun kalp atışı
      const bos = kare.indexOf('\n\n');
      const bas = kare.slice(0, bos);
      if (bas.startsWith('CONNECTED')) {
        gonder('SUBSCRIBE', { id: 'olay', destination: `/topic/rooms/${ODA}/events` });
        gonder('SUBSCRIBE', { id: 'durum', destination: `/app/rooms/${ODA}/state` });
      } else if (bas.startsWith('MESSAGE') && bas.includes('subscription:durum')) {
        hazir = true;
        hazirSayisi.add(1);
      } else if (bas.startsWith('MESSAGE') && bas.includes('subscription:olay')) {
        const olay = JSON.parse(kare.slice(bos + 2).replace(/\0[\r\n]*$/, ''));
        if (olay.type !== 'MESSAGE_CREATED' || gorulen.has(olay.payload.id)) return;
        gorulen.add(olay.payload.id);
        teslim.add(1);
        istekten.add(an - Number(olay.payload.content.split(' ')[1]));
        olaydan.add(an - Date.parse(olay.at));
      } else if (bas.startsWith('ERROR')) {
        console.error(bas);
      }
    });
    soket.setInterval(() => soket.send('\n'), 5000);
    soket.setTimeout(() => {
      kapatildi = true;
      gonder('DISCONNECT', {});
      soket.close();
    }, DINLEME * 1000);
  });
  check(null, {
    'el sıkışma 101': () => cevap && cevap.status === 101,
    'abonelik kuruldu': () => hazir,
    'bağlantı sonuna kadar açık kaldı': () => kapatildi,
    'bütün mesajlar geldi': () => gorulen.size === BEKLENEN,
  });
}

export function yazar({ tokenlar }) {
  const token = tokenlar[(__VU - 1) % YAZAR];
  const basla = Date.now();
  const cevap = http.post(`${ADRES}/api/rooms/${ODA}/messages`,
    JSON.stringify({ content: `ws ${basla} ${__VU}-${__ITER}` }),
    { headers: { ...json, Authorization: `Bearer ${token}` } });
  if (check(cevap, { 'mesaj yazıldı': (c) => c.status === 201 })) yazilan.add(1);
  sleep(Math.max(0, 1 - (Date.now() - basla) / 1000)); // yazar başına saniyede bir mesaj
}

export function handleSummary(veri) {
  const m = veri.metrics;
  const sayi = (ad) => (m[ad] ? m[ad].values.count : 0);
  const satir = (ad, x) => (x ? `${ad.padEnd(22)} n=${x.values.count}  med=${x.values.med.toFixed(1)}`
    + `  p95=${x.values['p(95)'].toFixed(1)}  p99=${x.values['p(99)'].toFixed(1)}  max=${x.values.max.toFixed(1)}`
    : `${ad}: ölçüm yok`);
  const tutmayan = Object.entries(m)
    .filter(([, x]) => x.thresholds && Object.values(x.thresholds).some((e) => !e.ok)).map(([ad]) => ad);
  return { stdout: [
    `${BAGLANTI} bağlantı, ${YAZAR} yazar x ${MESAJ} mesaj (saniyede ${YAZAR} mesaj), süreler ms`,
    `hazır abone=${sayi('hazir_abone')}  yazılan=${sayi('yazilan')}/${BEKLENEN}`
      + `  teslim=${sayi('teslim')}/${BEKLENEN * BAGLANTI}`,
    satir('istek gönderiminden', m.teslim_istekten),
    satir('olayın at alanından', m.teslim_olaydan),
    `kontrol: ${m.checks.values.passes} geçti, ${m.checks.values.fails} kaldı`,
    `tutmayan eşik: ${tutmayan.length ? tutmayan.join(', ') : 'yok'}`,
    '',
  ].join('\n') };
}
