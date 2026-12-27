// PRF-01: 50 eşzamanlı kullanıcının tekil kayıt ve sayfalı liste istekleri. perf/seed.sql verisi gerekir.
// Çalıştırma ve sonuçlar: docs/performans.md. WARMUP (varsayılan 1m) ve DURATION (5m) ile kısaltılabilir.
import http from 'k6/http';
import { check, fail, sleep } from 'k6';
import { Counter, Trend } from 'k6/metrics';

const ADRES = __ENV.BASE_URL || 'http://localhost:8077';
const PAROLA = 'Perf.2026!';
const KULLANICI = 50;
const ISINMA = __ENV.WARMUP || '1m';
const SURE = __ENV.DURATION || '5m';

// Ölçülen isteklerin karışımı (ağırlıklar toplamı 100; yaklaşık %10 yazma).
const KARISIM = [
  [14, 'oda_listesi'], [10, 'oda_arama'], [10, 'oda'], [10, 'uyeler'], [18, 'mesajlar_ilk'],
  [6, 'mesajlar_derin'], [3, 'mesaj'], [7, 'kuyruk'], [6, 'gecmis'], [6, 'calisma_listesi'], [10, 'mesaj_yaz'],
];

const girisSuresi = new Trend('giris_suresi', true);
// Arama ve geçmiş cevapları boş gelirse uç ölçülmüş sayılmaz: kullanıcılar ve aramalar dolu cevap verecek seçilir.
const doluCevap = new Counter('dolu_cevap');
const bosCevap = new Counter('bos_cevap');

const ARAMALAR = ['type=STUDY', 'visibility=PUBLIC', 'visibility=PRIVATE', 'q=java', 'type=WATCH&sort=name,asc',
  'q=film&visibility=PUBLIC'];

const esikler = {
  'http_req_duration{scenario:olcum}': ['p(95)<300'],
  'http_reqs{scenario:olcum}': ['count>0'],
  'http_req_failed{scenario:olcum}': ['rate==0'],
  'checks{scenario:olcum}': ['rate==1'],
  'dolu_cevap{scenario:olcum}': ['count>0'],
  'bos_cevap{scenario:olcum}': ['count==0'],
};
for (const [, ad] of KARISIM) esikler[`http_req_duration{scenario:olcum,name:${ad}}`] = ['p(95)<300'];

export const options = {
  scenarios: {
    isinma: { executor: 'constant-vus', vus: KULLANICI, duration: ISINMA, gracefulStop: '0s' },
    olcum: { executor: 'constant-vus', vus: KULLANICI, duration: SURE, startTime: ISINMA },
  },
  thresholds: esikler,
  setupTimeout: '2m',
  summaryTrendStats: ['count', 'med', 'p(95)', 'p(99)', 'max'],
};

const json = { 'Content-Type': 'application/json' };
const yetkili = (token, ad) => ({ headers: { ...json, Authorization: `Bearer ${token}` }, tags: { name: ad } });

// Oda bir arama sorgusuna (ör. "type=WATCH&sort=name,asc") uyuyor mu?
function uyar(oda, sorgu) {
  return sorgu.split('&').every((parca) => {
    const [ad, deger] = parca.split('=');
    if (ad === 'q') return oda.name.toLowerCase().includes(deger.toLowerCase());
    return ad === 'sort' || oda[ad] === deger;
  });
}

// Girişler ölçümden önce, tek tek yapılır (Argon2); süreleri ayrı yazılır. İki geçmiş listesi de dolu, izleme ve
// çalışma odası üyeliği olan ve her aramada sonuç alan ilk 50 kullanıcı seçilir. Beklenen sayılar burada, bütün
// görünür odalardan hesaplanır; ölçüm sırasında oda ve oturum eklenmez.
export function setup() {
  const kullanicilar = [];
  for (let k = 1; kullanicilar.length < KULLANICI && k <= 1000; k++) {
    const username = `perf${String(k).padStart(4, '0')}`;
    const giris = http.post(`${ADRES}/api/auth/login`, JSON.stringify({ username, password: PAROLA }),
      { headers: json, tags: { name: 'giris' } });
    if (giris.status !== 200) fail(`giriş yapılamadı: ${username} ${giris.status} ${giris.body}`);
    girisSuresi.add(giris.timings.duration);
    const token = giris.json('accessToken');
    const gecmis = http.get(`${ADRES}/api/me/history`, yetkili(token, 'hazirlik'));
    if (gecmis.status !== 200) fail(`geçmiş okunamadı: ${gecmis.status}`);
    if (!gecmis.json('interviews.totalElements') || !gecmis.json('studySessions.totalElements')) continue;
    const gorunen = [];
    for (let sayfa = 0; sayfa < 5; sayfa++) {
      const liste = http.get(`${ADRES}/api/rooms?size=100&page=${sayfa}`, yetkili(token, 'hazirlik'));
      if (liste.status !== 200) fail(`oda listesi okunamadı: ${liste.status}`);
      gorunen.push(...liste.json('content'));
    }
    const uyesi = gorunen.filter((o) => o.myRole);
    const idler = (tip, rol) => uyesi.filter((o) => o.type === tip && (!rol || o.myRole === rol)).map((o) => o.id);
    const beklenen = {};
    for (const sorgu of ARAMALAR) beklenen[sorgu] = gorunen.filter((o) => uyar(o, sorgu)).length;
    const izleme = idler('WATCH');
    const calisma = idler('STUDY');
    if (izleme.length && calisma.length && Object.values(beklenen).every((n) => n > 0)) {
      kullanicilar.push({
        token, izleme, calisma, beklenen,
        odalar: uyesi.map((o) => o.id),
        calismaAdlari: Object.fromEntries(uyesi.filter((o) => o.type === 'STUDY').map((o) => [o.id, o.name])),
        // Mülakat odasının sahibi iki tamamlanmış mülakatta görüşmeci, moderatörü adaydır.
        gorusmeci: 2 * idler('INTERVIEW', 'OWNER').length,
        aday: 2 * idler('INTERVIEW', 'MODERATOR').length,
      });
    }
  }
  if (kullanicilar.length < KULLANICI) fail('yeterli kullanıcı yok; seed.sql yüklü mü?');
  return { kullanicilar };
}

// Arama cevabı: sayı beklenenle aynı, her oda süzgece uyuyor ve bu kullanıcıya görünür.
function aramaDogru(cevap, sorgu, ben) {
  const odalar = cevap.json('content');
  const toplam = cevap.json('totalElements');
  return toplam === ben.beklenen[sorgu] && odalar.length === Math.min(toplam, 20)
    && odalar.every((o) => uyar(o, sorgu) && (o.myRole !== null) === ben.odalar.includes(o.id)
      && (o.visibility === 'PUBLIC' || o.myRole !== null));
}

// Geçmiş cevabı: mülakat sayısı ve rolleri kullanıcının odalarıyla, çalışmalar üyesi olduğu odalarla tutarlı.
function gecmisDogru(cevap, ben) {
  const mulakat = cevap.json('interviews');
  const calisma = cevap.json('studySessions');
  const rolSayisi = (rol) => mulakat.content.filter((m) => m.role === rol).length;
  return mulakat.totalElements === ben.gorusmeci + ben.aday
    && rolSayisi('INTERVIEWER') === ben.gorusmeci && rolSayisi('CANDIDATE') === ben.aday
    && mulakat.content.every((m) => /^Konu [12]$/.test(m.topic) && m.givenFeedback && m.receivedFeedback)
    && calisma.content.length === Math.min(calisma.totalElements, 20)
    && calisma.content.every((c) => {
      const parca = /^Çalışma [123] \/ oda (\d+)$/.exec(c.title);
      return parca !== null && ben.calismaAdlari[parca[1]] === c.roomName;
    });
}

// Boş cevabı ayrıca sayar.
function say(dolu) {
  doluCevap.add(dolu ? 1 : 0);
  bosCevap.add(dolu ? 0 : 1);
}

const biri = (dizi) => dizi[Math.floor(Math.random() * dizi.length)];
let sonMesaj; // sanal kullanıcının son okuduğu sayfadan bir mesaj: {oda, id}

function sec() {
  let r = Math.random() * 100;
  for (const [agirlik, ad] of KARISIM) {
    r -= agirlik;
    if (r < 0) return ad;
  }
  return KARISIM[0][1];
}

const dolu = (cevap) => cevap.json('content').length > 0;

export default function ({ kullanicilar }) {
  const ben = kullanicilar[(__VU - 1) % kullanicilar.length];
  const oda = biri(ben.odalar);
  let ad = sec();
  if (ad === 'mesaj' && !sonMesaj) ad = 'mesajlar_ilk';
  const al = (yol) => http.get(ADRES + yol, yetkili(ben.token, ad));
  let cevap;
  let govde;

  if (ad === 'oda_listesi') {
    cevap = al(`/api/rooms?page=${biri([0, 0, 0, 1, 2])}`);
    govde = dolu;
  } else if (ad === 'oda_arama') {
    const sorgu = biri(ARAMALAR);
    cevap = al(`/api/rooms?${sorgu}`);
    govde = (c) => aramaDogru(c, sorgu, ben);
    say(cevap.status === 200 && cevap.json('content').length > 0);
  } else if (ad === 'oda') {
    cevap = al(`/api/rooms/${oda}`);
    govde = (c) => c.json('id') === oda;
  } else if (ad === 'uyeler') {
    cevap = al(`/api/rooms/${oda}/members`);
    govde = dolu;
  } else if (ad === 'mesajlar_ilk' || ad === 'mesajlar_derin') {
    // Derin sayfa: 200 mesajın en eski 20'si (yeni yazılanlarla biraz öne kayar).
    cevap = al(`/api/rooms/${oda}/messages?page=${ad === 'mesajlar_ilk' ? 0 : 9}`);
    govde = (c) => c.json('content').length === 20 && c.json('totalElements') >= 200;
    if (cevap.status === 200) sonMesaj = { oda, id: biri(cevap.json('content')).id };
  } else if (ad === 'mesaj') {
    cevap = al(`/api/rooms/${sonMesaj.oda}/messages/${sonMesaj.id}`);
    govde = (c) => c.json('id') === sonMesaj.id;
  } else if (ad === 'kuyruk') {
    cevap = al(`/api/rooms/${biri(ben.izleme)}/videos`);
    govde = (c) => c.json().length > 0;
  } else if (ad === 'gecmis') {
    cevap = al('/api/me/history');
    govde = (c) => gecmisDogru(c, ben);
    say(cevap.status === 200 && cevap.json('interviews.content').length > 0
      && cevap.json('studySessions.content').length > 0);
  } else if (ad === 'calisma_listesi') {
    cevap = al(biri([`/api/study-sessions?roomId=${biri(ben.calisma)}`, '/api/study-sessions']));
    govde = dolu;
  } else {
    const content = `yük testi mesajı ${__VU}-${__ITER}`;
    cevap = http.post(`${ADRES}/api/rooms/${oda}/messages`, JSON.stringify({ content }), yetkili(ben.token, ad));
    govde = (c) => c.json('content') === content;
  }

  const beklenen = ad === 'mesaj_yaz' ? 201 : 200;
  check(cevap, {
    'durum kodu': (c) => c.status === beklenen,
    'gövde': (c) => c.status === beklenen && govde(c),
  });
  sleep(0.5 + Math.random()); // düşünme süresi: 0,5-1,5 sn, ortalama 1 sn
}

export function handleSummary(veri) {
  const ms = (x) => (x === undefined ? '-' : x.toFixed(1));
  const satir = (ad, m) => `${ad.padEnd(18)} n=${String(m.values.count).padStart(6)}  med=${ms(m.values.med)}`
    + `  p95=${ms(m.values['p(95)'])}  p99=${ms(m.values['p(99)'])}  max=${ms(m.values.max)}`;
  const m = veri.metrics;
  const olcum = m['http_req_duration{scenario:olcum}'];
  const istek = m['http_reqs{scenario:olcum}'].values.count;
  const hata = m['http_req_failed{scenario:olcum}'].values;
  const kontrol = m['checks{scenario:olcum}'].values;
  const tutmayan = Object.entries(m)
    .filter(([, x]) => x.thresholds && Object.values(x.thresholds).some((e) => !e.ok)).map(([ad]) => ad);
  const satirlar = [
    `süre: ısınma ${ISINMA}, ölçüm ${SURE}, ${KULLANICI} sanal kullanıcı (süreler ms)`,
    satir('giriş (Argon2)', m.giris_suresi),
    satir('TÜMÜ (ölçüm)', olcum),
    ...KARISIM.map(([, ad]) => satir(ad, m[`http_req_duration{scenario:olcum,name:${ad}}`])),
    `istek=${istek}  hata oranı=${hata.rate}  kontrol: ${kontrol.passes} geçti, ${kontrol.fails} kaldı`,
    `arama ve geçmiş: ${m['dolu_cevap{scenario:olcum}'].values.count} dolu, `
      + `${m['bos_cevap{scenario:olcum}'].values.count} boş cevap`,
    `tutmayan eşik: ${tutmayan.length ? tutmayan.join(', ') : 'yok'}`,
  ];
  return { stdout: `${satirlar.join('\n')}\n` };
}
