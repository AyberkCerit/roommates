#!/usr/bin/env node
// Bir odanın gerçek zamanlı olaylarını terminalde gösterir (STOMP, WebSocket). Node 22+ yeter, paket gerekmez.
// Kullanım: node scripts/watch-room.mjs <kullanıcı> <oda no> [--play | --pause | --seek 90 | --load <video no>]
//           [--password <parola>]
// Adres BASE_URL ortam değişkenidir (varsayılan http://localhost:8080). Çıkış: Ctrl+C.
import { parseArgs } from 'node:util';

const KULLANIM = 'Kullanım: node scripts/watch-room.mjs <kullanıcı> <oda no> '
  + '[--play | --pause | --seek 90 | --load <video no>] [--password <parola>]';
const PAROLALAR = { admin: 'Admin.2026!', ayse: 'Ayse.2026!', mehmet: 'Mehmet.2026!' }; // diğerleri demo parolası
const ATIS = 10_000; // sunucunun beklediği kalp atışı aralığı (ms)
// Yeniden bağlanmadan önce beklenir: sunucunun kapattığı bağlantı yerini bir süre daha tutar.
const BEKLEME = 5_000;

let secenekler, kullanici, oda, komut;
try {
  const { values, positionals } = parseArgs({ allowPositionals: true, options: {
    play: { type: 'boolean' }, pause: { type: 'boolean' }, seek: { type: 'string' }, load: { type: 'string' },
    password: { type: 'string' } } });
  secenekler = values;
  [kullanici, oda] = positionals;
  const komutlar = [
    values.play && { action: 'PLAY' },
    values.pause && { action: 'PAUSE' },
    values.seek !== undefined && { action: 'SEEK', positionSeconds: Number(values.seek) },
    values.load !== undefined && { action: 'LOAD', videoId: Number(values.load) },
  ].filter(Boolean);
  komut = komutlar[0];
  const sayilar = [values.seek, values.load].filter((s) => s !== undefined);
  if (positionals.length !== 2 || !/^\d+$/.test(oda) || komutlar.length > 1
      || sayilar.some((s) => s.trim() === '' || !Number.isFinite(Number(s)))) throw new Error();
} catch {
  console.error(KULLANIM);
  process.exit(2);
}
const ADRES = (process.env.BASE_URL || 'http://localhost:8080').replace(/\/+$/, '');

let soket, kalp, yenidenDeneme, token, oynatma, sonCevap, bitti = false;
const uyeler = new Map();
// Kareler geldiği sırayla işlenir: üye listesi okunurken sonraki olay öne geçmesin.
let kuyruk = Promise.resolve();
const sirayla = (is) => { kuyruk = kuyruk.then(is).catch((hata) => yaz('HATA', temiz(hata.message))); };

const saat = (an) => new Date(an ?? Date.now()).toLocaleTimeString('tr-TR');
const yaz = (tur, metin, an) => console.log(`${saat(an)}  ${tur.padEnd(20)} ${metin}`);
// Başkasının yazdığı metindeki denetim karakterleri terminale gitmesin.
const temiz = (metin) => String(metin).replace(/[\u0000-\u001f\u007f-\u009f\u2028-\u202e\u2066-\u2069]/g, ' ');
const kisi = (id) => (uyeler.has(id) ? `${uyeler.get(id)} (#${id})` : `kullanıcı #${id}`);
const sure = (sn) => `${Math.floor(sn / 60)}:${String(Math.floor(sn % 60)).padStart(2, '0')}`;
// Mikrosaniyeli sunucu zamanlarını karşılaştırılabilir metne çevirir.
const sira = (an) => {
  if (!an) return '';
  const [saniye, kesir = ''] = an.replace('Z', '').split('.');
  return `${saniye}.${kesir.padEnd(9, '0')}`;
};
// Konum = positionSeconds + (serverTime - measuredAt, en az 0) + cevap geldiğinden beri geçen süre
function konum() {
  if (!oynatma.playing) return oynatma.positionSeconds;
  const sunucuda = Math.max(Date.parse(oynatma.serverTime) - Date.parse(oynatma.measuredAt), 0);
  return oynatma.positionSeconds + (sunucuda + Date.now() - sonCevap) / 1000;
}
const videoMetni = () => (oynatma.videoId == null ? 'video yüklü değil'
  : `video #${oynatma.videoId} (${temiz(oynatma.youtubeVideoId)}) `
    + `${oynatma.playing ? 'oynuyor' : 'duraklatıldı'}, konum ${sure(konum())}`);
// Daha eski measuredAt taşıyan durum atılır: istemciler olayları farklı sırada görebilir.
function oynatmaAl(yeni) {
  if (oynatma && sira(yeni.measuredAt) < sira(oynatma.measuredAt)) return false;
  oynatma = yeni;
  sonCevap = Date.now();
  return true;
}
const evreMetni = (evre) => `${{ FOCUS: 'odak', BREAK: 'mola', DONE: 'bitti' }[evre.kind] ?? evre.kind}, `
  + `tur ${evre.round}, kalan ${sure(evre.remainingSeconds)}`;

async function api(yol, govde) {
  const cevap = await fetch(ADRES + yol, {
    method: govde ? 'POST' : 'GET',
    headers: { 'Content-Type': 'application/json', ...(token && { Authorization: `Bearer ${token}` }) },
    body: govde && JSON.stringify(govde),
    signal: AbortSignal.timeout(5_000), // yanıtsız istek sıradaki kareleri bekletmesin
  });
  const veri = await cevap.json().catch(() => ({}));
  if (!cevap.ok) throw Object.assign(new Error(veri.message ?? `HTTP ${cevap.status}`), { kod: cevap.status });
  return veri;
}
async function uyeleriOku() {
  try {
    const sayfa = await api(`/api/rooms/${oda}/members?size=100`);
    for (const uye of sayfa.content) uyeler.set(uye.userId, temiz(uye.username));
  } catch { /* adlar yalnız okunaklılık içindir; ret zaten abonelikte görünür */ }
}

const metin = {
  MESSAGE_CREATED: (m) => `${temiz(m.authorName)}: ${temiz(m.content)} (mesaj #${m.id})`,
  MESSAGE_UPDATED: (m) => `${temiz(m.authorName)} düzenledi: ${temiz(m.content)} (mesaj #${m.id})`,
  MESSAGE_DELETED: (id) => `mesaj #${id} silindi`,
  QUEUE_CHANGED: (p) => `video kuyruğu değişti (video #${p.videoId})`,
  SESSION_CHANGED: (p) => `${p.kind === 'STUDY' ? 'çalışma' : 'mülakat'} oturumu #${p.sessionId} değişti`,
  PHASE_CHANGED: (p) => `oturum #${p.sessionId}: ${evreMetni(p.phase)}`,
  PARTICIPANTS_CHANGED: (p) => `oturum #${p.sessionId} katılımcıları değişti: ${kisi(p.userId)}`,
  MEMBERS_CHANGED: (p) => `üyelik değişti: ${kisi(p.userId)}`,
  MEMBER_REMOVED: (p) => `${kisi(p.userId)} odadan çıktı ya da çıkarıldı`,
  PRESENCE_CHANGED: (p) => `${kisi(p.userId)} ${p.online ? 'çevrimiçi' : 'çevrimdışı'}`,
};

async function olayAl({ type, at, payload }) {
  if (type === 'MEMBERS_CHANGED' || (type === 'PRESENCE_CHANGED' && !uyeler.has(payload.userId))) await uyeleriOku();
  if (type === 'PLAYBACK_CHANGED') {
    if (oynatmaAl(payload)) yaz(type, videoMetni(), at);
  } else if (type === 'ROOM_DELETED') {
    yaz(type, 'oda silindi', at);
    bitir();
  } else {
    yaz(type, metin[type]?.(payload) ?? '', at);
  }
}

const gonder = (komutAdi, basliklar, govde = '') => soket.send(
  [komutAdi, ...Object.entries(basliklar).map(([ad, deger]) => `${ad}:${deger}`), '', govde].join('\n') + '\0');

function kareAl(kare) {
  const bos = /\r?\n\r?\n/.exec(kare);
  const [tur, ...satirlar] = kare.slice(0, bos.index).split(/\r?\n/);
  const basliklar = Object.fromEntries(satirlar.map((s) => [s.slice(0, s.indexOf(':')),
    s.slice(s.indexOf(':') + 1).replace(/\\(.)/g, (_, h) => ({ c: ':', n: '\n', r: '\r' })[h] ?? h)]));
  const govde = kare.slice(bos.index + bos[0].length).replace(/\0[\r\n]*$/, '');
  if (tur === 'CONNECTED') {
    // Önce hatalar ve olaylar, sonra durum: arada olan hiçbir şey kaçmaz.
    gonder('SUBSCRIBE', { id: 'hata', destination: '/user/queue/errors' });
    gonder('SUBSCRIBE', { id: 'olay', destination: `/topic/rooms/${oda}/events` });
    gonder('SUBSCRIBE', { id: 'durum', destination: `/app/rooms/${oda}/state` });
  } else if (tur === 'ERROR') {
    yaz('REDDEDİLDİ', temiz(basliklar.message));
    process.exitCode = 1;
    bitir();
  } else if (basliklar.subscription === 'hata') {
    const hata = JSON.parse(govde);
    yaz('HATA', `${hata.status}: ${temiz(hata.message)}`);
  } else if (basliklar.subscription === 'olay') {
    return olayAl(JSON.parse(govde));
  } else if (basliklar.subscription === 'durum') {
    const { playback, phase, onlineUserIds } = JSON.parse(govde);
    yaz('DURUM', `çevrimiçi: ${onlineUserIds.map(kisi).join(', ')}`);
    if (playback && oynatmaAl(playback)) yaz('DURUM', videoMetni());
    if (phase) yaz('DURUM', `çalışan oturum: ${evreMetni(phase)}`);
    if (komut) { // bir kez gönderilir, yeniden bağlanınca yinelenmez
      gonder('SEND', { destination: `/app/rooms/${oda}/playback`, 'content-type': 'application/json' },
        JSON.stringify(komut));
      yaz('KOMUT', `gönderildi: ${komut.action}`);
      komut = undefined;
    }
  }
}

function koptu(neden) {
  clearInterval(kalp);
  soket = undefined;
  if (bitti) return;
  yaz('BAĞLANTI', `${neden}; ${BEKLEME / 1000} saniye sonra yeniden denenecek`);
  yenidenDeneme = setTimeout(baglan, BEKLEME);
}

async function baglan() {
  try {
    token = undefined; // token süresi dolunca sunucu bağlantıyı kapatır; her seferinde yeniden giriş yapılır
    token = (await api('/api/auth/login', { username: kullanici,
      password: secenekler.password ?? PAROLALAR[kullanici] ?? 'Demo.2026!' })).accessToken;
    await uyeleriOku();
  } catch (hata) {
    if (hata.kod >= 400 && hata.kod < 500) {
      yaz('REDDEDİLDİ', `giriş yapılamadı: ${temiz(hata.message)}`);
      process.exitCode = 1;
      return bitir();
    }
    return koptu(`sunucuya ulaşılamadı (${ADRES})`);
  }
  if (bitti) return;
  const yeni = new WebSocket(`${ADRES.replace(/^http/, 'ws')}/ws`);
  soket = yeni;
  let sonVeri = Date.now();
  yeni.onopen = () => {
    gonder('CONNECT', { 'accept-version': '1.2', host: new URL(ADRES).hostname,
      'heart-beat': `${ATIS},${ATIS}`, Authorization: `Bearer ${token}` });
  };
  yeni.onmessage = ({ data }) => {
    sonVeri = Date.now();
    const kare = String(data).replace(/^[\r\n]+/, ''); // yalnız satır sonu: sunucunun kalp atışı
    if (kare) sirayla(() => soket === yeni && kareAl(kare));
  };
  // ERROR karesi gelmeden kapanan bağlantı ret değildir: yeniden bağlanılır.
  // Kapanış da sıraya girer: önce gelen kareler (ör. ROOM_DELETED) işlenir.
  yeni.onclose = () => sirayla(() => soket === yeni && koptu('bağlantı kapandı'));
  yeni.onerror = () => {}; // ardından onclose gelir
  let sayac = 0;
  kalp = setInterval(() => {
    if (Date.now() - sonVeri > 3 * ATIS) {
      yeni.close();
      return koptu('sunucudan ses gelmiyor');
    }
    if (yeni.readyState === WebSocket.OPEN) yeni.send('\n');
    if (oynatma?.playing && ++sayac % 2 === 1) yaz('KONUM', videoMetni());
  }, ATIS / 2);
}

function bitir() {
  bitti = true;
  clearInterval(kalp);
  clearTimeout(yenidenDeneme);
  if (soket?.readyState === WebSocket.OPEN) {
    gonder('DISCONNECT', {});
    soket.close(1000);
  } else {
    soket?.close();
  }
  // Kapanışa cevap gelmezse de program biter.
  setTimeout(() => process.exit(), 1000).unref();
}

process.on('SIGINT', bitir);
process.on('SIGTERM', bitir);
yaz('BAĞLANTI', `${kullanici} olarak oda ${oda} izlenecek (${ADRES}); çıkmak için Ctrl+C`);
baglan();
