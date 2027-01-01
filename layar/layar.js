// Layar buatan Voriella. Aplikasi mengirim isinya lewat window.layar; yang keluar lewat Aplikasi.kirim, hanya data, dan aplikasi
// yang memutuskan apa yang dikerjakan. Tidak ada HTML atau skrip dari Voriella yang pernah dijalankan di sini.
import {html, css, render} from 'lit';
import {z} from 'zod';
import '@a2ui/lit';
import {MessageProcessor, DataContext, STRICT_VALIDATION, setMarkdownRenderer} from '@a2ui/web_core/v1_0';
import {renderMarkdown} from '@a2ui/markdown-it';
import {katalog, KATALOG, sambungkan} from './katalog.js';

setMarkdownRenderer(renderMarkdown);
const badan = document.getElementById('layar');
badan.textContent = '';  // tadinya berisi pesan untuk WebView yang terlalu tua

// Rupa komponen dasar disamakan dengan aplikasinya, dan sasaran sentuhnya cukup besar untuk jari.
const RUPA = css`
  button, input, select, textarea { font: inherit; accent-color: var(--k-aksen); }
  button { min-height: 48px; min-width: 48px; }
  input[type=checkbox] { width: 22px; height: 22px; flex: none; }
  label { font-size: 16px; font-weight: 500; }
  :focus-visible { outline: 2px solid var(--k-aksen); outline-offset: 2px; }`;
for (const {element: e} of katalog.components.values()) e.styles = [e.styles ?? [], RUPA].flat();  // baru didaftarkan saat pertama kali digambar
const Tombol = katalog.components.get('Button').element.prototype;
{
  const semula = Tombol.updated;
  Tombol.updated = function (x) {
    semula?.call(this, x);
    const n = this.controller?.props?.accessibility?.label, b = this.renderRoot.querySelector('button');
    if (n) b?.setAttribute('aria-label', n); else b?.removeAttribute('aria-label');
  };
}
const kirim = o => window.Aplikasi.kirim(JSON.stringify(o));

const Segar = z.array(z.object({
  setiap: z.number().int().min(0).max(86400),
  panggil: z.object({'@call': z.enum(['bacaHp', 'jalankanAlat']), args: z.record(z.unknown())}).strict(),
}).strict()).max(6);

// ---- Permintaan ke aplikasi
let nomor = 0;
const menunggu = new Map();
sambungkan(apa => new Promise((ya, tidak) => {
  if (memeriksa) return ya({});
  menunggu.set(++nomor, {ya, tidak});
  kirim({t: 'panggil', id: nomor, ...apa});
}));

let galat = [], memeriksa = false, permukaan = null, jam = [], simpanNanti = 0, lepas = null;

function lapor(e) {
  const s = String(e?.message ?? e).slice(0, 600);
  if (memeriksa) { if (galat.length < 12 && !galat.includes(s)) galat.push(s); return; }
  const b = document.getElementById('kabar');
  b.textContent = s;
  b.hidden = false;
  clearTimeout(lapor.nanti);
  lapor.nanti = setTimeout(() => { b.hidden = true; }, 6000);
}
window.addEventListener('error', e => lapor(e.error ?? e.message));
window.addEventListener('unhandledrejection', e => lapor(e.reason));

async function jalankan(panggil) {
  try { await new DataContext(permukaan, '/').resolveDynamicValue(panggil); } catch (e) { lapor(e); }
}

function simpan() {
  clearTimeout(simpanNanti);
  if (!simpanNanti || !permukaan || memeriksa) return;
  simpanNanti = 0;
  const {langsung, ...data} = permukaan.dataModel.get('/') ?? {};
  kirim({t: 'simpan', data});
}
document.addEventListener('visibilitychange', () => { if (document.visibilityState === 'hidden') simpan(); });

function teks(n) {
  let s = n.nodeType === 3 ? n.data : n.localName === 'style' ? '' : '';
  for (const c of [...(n.shadowRoot?.childNodes ?? []), ...n.childNodes]) s += ' ' + teks(c);
  return s;
}

window.layar = {
  buka(p) {
    simpan();
    jam.forEach(clearInterval);
    lepas?.unsubscribe();
    jam = []; galat = []; permukaan = null; lepas = null;
    memeriksa = !!p.periksa;
    const pr = new MessageProcessor([katalog], a => {
      if (!memeriksa) kirim({t: 'aksi', nama: a.name, pesan: a.userMessage ?? '', rincian: a.context ?? {}});
    }, {validationConfig: STRICT_VALIDATION, unifiedOutbound: true, outboundListener: m => { if (m?.error) lapor(m.error.message ?? JSON.stringify(m.error)); }});
    pr.onSurfaceCreated(s => { permukaan = s; s.onError.subscribe(lapor); });
    try {
      const segar = Segar.safeParse(p.segar ?? []);
      if (!segar.success) throw new Error('segar: ' + segar.error.issues.map(i => `${i.path.join('.')}: ${i.message}`).join('; '));
      for (const s of segar.data) if (s.setiap && s.setiap < 5) throw new Error('segar: setiap sedikitnya 5 detik; 0 berarti sekali saat dibuka.');
      const ada = new Map((p.komponen ?? []).map(k => [k?.id, k]));
      for (const k of ada.values()) if (k?.component === 'Button' && ada.get(k.child)?.component === 'Icon' && !k.accessibility?.label) throw new Error(`Tombol ${k.id} hanya berisi ikon: beri accessibility {"label": "..."} supaya terbaca pembaca layar.`);
      for (const k of ada.values()) if (k?.component === 'TextField' && k.variant === 'obscured') throw new Error('TextField obscured tidak boleh: layar tidak menerima sandi.');
      if (p.data?.langsung) throw new Error('data: "langsung" diisi oleh bacaHp dan jalankanAlat, jangan ditulis sendiri.');
      pr.processMessages([{version: '1.0', createSurface: {surfaceId: 'layar', catalogId: KATALOG, components: p.komponen, dataModel: p.data ?? {}}}]);
      render(html`<a2ui-surface .surface=${permukaan}></a2ui-surface>`, badan);
      if (memeriksa) for (const s of segar.data) jalankan(s.panggil);
      else {
        lepas = permukaan.dataModel.subscribe('/', () => { clearTimeout(simpanNanti); simpanNanti = setTimeout(simpan, 400); });
        for (const s of segar.data) {
          let sibuk = false;
          const tik = async () => {
            if (sibuk || document.visibilityState !== 'visible') return;
            sibuk = true;
            try { await jalankan(s.panggil); } finally { sibuk = false; }
          };
          tik();
          if (s.setiap) jam.push(setInterval(tik, s.setiap * 1000));
        }
      }
    } catch (e) { lapor(e); }
    if (memeriksa) setTimeout(() => kirim({t: 'diperiksa', galat, teks: teks(badan).replace(/\s+/g, ' ').trim().slice(0, 1500)}), 500);
  },
  hasil(id, r) {
    const m = menunggu.get(id);
    menunggu.delete(id);
    if (r.galat !== undefined) m?.tidak(new Error(r.galat)); else m?.ya(r.nilai);
  },
  simpan,
};
kirim({t: 'siap'});
