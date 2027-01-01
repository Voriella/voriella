// Katalog layar Voriella (A2UI v1.0): katalog dasar, komponen tambahan, dan fungsi yang bekerja di layar tanpa model.
import {z} from 'zod';
import {html, nothing, css, svg} from 'lit';
import {
  basicCatalog, Catalog, A2uiLitElement, createFunctionImplementation,
  DynamicNumberSchema, DynamicStringSchema, DynamicValueSchema,
} from '@a2ui/web_core/v1_0';

export const KATALOG = 'https://voriella.invalid/katalog/layar/v1.json';

// Yang memuat alamat luar tidak ditawarkan: layar ini tidak punya jaringan, dan alamat bisa membawa data keluar.
const DIBUANG = new Set(['Video', 'AudioPlayer', 'Image', 'openUrl']);

const FORMAT = z.enum(['text', 'number', 'percent', 'bytes', 'mib', 'duration', 'time', 'status'])
  .describe('Cara menampilkan nilai: text, number (2 desimal maks), percent, bytes, mib (nilai dalam MiB), duration (detik), time (epoch ms), status (lencana warna).');

// ---------------------------------------------------------------- utilitas format
export function formatNilai(v, f = 'text') {
  if (v === null || v === undefined || v === '') return '–';
  const n = Number(v);
  switch (f) {
    case 'number': return Number.isFinite(n) ? n.toLocaleString('id-ID', {maximumFractionDigits: 2}) : String(v);
    case 'percent': return Number.isFinite(n) ? n.toLocaleString('id-ID', {maximumFractionDigits: 1}) + '%' : String(v);
    case 'bytes': {
      if (!Number.isFinite(n)) return String(v);
      const u = ['B', 'KiB', 'MiB', 'GiB', 'TiB']; let x = n, i = 0;
      while (Math.abs(x) >= 1024 && i < u.length - 1) { x /= 1024; i++; }
      return x.toLocaleString('id-ID', {maximumFractionDigits: i ? 1 : 0}) + ' ' + u[i];
    }
    case 'mib': return Number.isFinite(n) ? formatNilai(n * 1048576, 'bytes') : String(v);
    case 'duration': {
      if (!Number.isFinite(n)) return String(v);
      const d = Math.floor(n / 86400), h = Math.floor(n % 86400 / 3600), m = Math.floor(n % 3600 / 60);
      return d ? `${d}h ${h}j` : h ? `${h}j ${m}m` : m ? `${m}m ${Math.floor(n % 60)}d` : `${Math.floor(n)}d`;
    }
    case 'time': return Number.isFinite(n) ? new Date(n).toLocaleTimeString('id-ID', {hour: '2-digit', minute: '2-digit', second: '2-digit'}) : String(v);
    default: return typeof v === 'object' ? JSON.stringify(v) : String(v);
  }
}

const STATUS_OK = ['ok', 'running', 'healthy', 'up', 'online', 'active', 'aktif', 'hidup'];
const STATUS_WARN = ['warn', 'warning', 'paused', 'restarting', 'degraded', 'starting', 'created'];
const STATUS_CRIT = ['crit', 'critical', 'exited', 'dead', 'down', 'unhealthy', 'error', 'stopped', 'mati', 'offline', 'removing'];
export function kelasStatus(v) {
  const s = String(v ?? '').toLowerCase().split(/[\s(]/)[0];
  if (STATUS_OK.includes(s)) return 'ok';
  if (STATUS_WARN.includes(s)) return 'warn';
  if (STATUS_CRIT.includes(s)) return 'crit';
  return 'netral';
}

const gayaDasar = css`
  :host{display:block;font:500 15px/1.45 Figtree,sans-serif;color:var(--k-teks,#1f2937)}
  .ok{--w:var(--baik)}.warn{--w:var(--awas)}.crit{--w:var(--gawat)}.netral{--w:var(--k-redup)}
  .lencana{display:inline-flex;align-items:center;gap:6px;padding:1px 8px;border-radius:999px;font-size:12px;
    background:color-mix(in srgb,var(--w) 14%,transparent);color:var(--w);font-weight:600;white-space:nowrap}
  .lencana::before{content:"";width:7px;height:7px;border-radius:50%;background:var(--w)}
  .redup{color:var(--k-redup,#6b7280)}`;

function getPath(obj, key) {
  if (obj == null || key == null) return undefined;
  return String(key).split('.').reduce((o, k) => (o == null ? undefined : o[k]), obj);
}

// ---------------------------------------------------------------- Meter
export const MeterApi = {
  name: 'Meter',
  schema: z.object({
    label: DynamicStringSchema.describe('Label di kiri atas.'),
    value: DynamicNumberSchema.describe('Nilai saat ini (biasanya {"@path": ...}).'),
    max: DynamicNumberSchema.describe('Nilai maksimum; default 100.').optional(),
    unit: z.string().describe('Satuan di belakang angka, mis. "%", " MiB", "°C".').optional(),
    format: FORMAT.optional(),
    warnAt: z.number().describe('Ambang kuning (nilai mutlak, bukan persen).').optional(),
    critAt: z.number().describe('Ambang merah (nilai mutlak, bukan persen).').optional(),
  }).strict().describe('Bar horizontal satu nilai numerik dengan warna ambang (hijau/kuning/merah).'),
};
class LayarMeter extends A2uiLitElement {
  static tagName = 'layar-meter';
  static styles = [gayaDasar, css`
    :host{min-width:140px}
    .atas{display:flex;justify-content:space-between;gap:8px;margin-bottom:4px}
    .bar{height:10px;border-radius:5px;background:var(--k-garis,#e5e7eb);overflow:hidden}
    .isi{height:100%;background:var(--w);transition:width .5s}`];
  render() {
    const p = this.controller?.props; if (!p) return nothing;
    const max = Number(p.max ?? 100) || 100, v = Number(p.value);
    const pct = Number.isFinite(v) ? Math.max(0, Math.min(100, v / max * 100)) : 0;
    const k = !Number.isFinite(v) ? 'netral' : p.critAt != null && v >= p.critAt ? 'crit' : p.warnAt != null && v >= p.warnAt ? 'warn' : 'ok';
    const teks = Number.isFinite(v) ? (p.format ? formatNilai(v, p.format) : v.toLocaleString('id-ID', {maximumFractionDigits: 1})) + (p.unit ?? '') : '–';
    return html`<div class="atas"><span>${p.label}</span><b data-nilai>${teks}</b></div>
      <div class="bar ${k}"><div class="isi" style="width:${pct}%"></div></div>`;
  }
}

// ---------------------------------------------------------------- Stat
export const StatApi = {
  name: 'Stat',
  schema: z.object({
    label: DynamicStringSchema.describe('Judul kecil di atas angka.'),
    value: DynamicValueSchema.describe('Nilai utama.'),
    format: FORMAT.optional(),
    unit: z.string().describe('Satuan di belakang angka.').optional(),
    sub: DynamicStringSchema.describe('Keterangan kecil di bawah angka.').optional(),
  }).strict().describe('Angka besar dengan label (KPI).'),
};
class LayarStat extends A2uiLitElement {
  static tagName = 'layar-stat';
  static styles = [gayaDasar, css`:host{min-width:64px;padding-right:8px}
    .l{font-size:12px;text-transform:uppercase;letter-spacing:.04em}
    .v{font-size:28px;font-weight:650;font-variant-numeric:tabular-nums;line-height:1.25;white-space:nowrap}
    .v.sedang{font-size:21px} .v.panjang{font-size:17px;white-space:normal}`];
  render() {
    const p = this.controller?.props; if (!p) return nothing;
    const f = p.format ?? (typeof p.value === 'string' ? 'text' : 'number');  // jam "01.18" bukan angka
    const v = f === 'status' ? html`<span class="lencana ${kelasStatus(p.value)}">${p.value ?? '–'}</span>` : formatNilai(p.value, f) + (p.unit ?? '');
    const ukuran = typeof v !== 'string' || v.length < 6 ? '' : v.length < 11 ? 'sedang' : 'panjang';  // satuannya jangan turun ke baris berikutnya
    return html`<div class="l redup">${p.label}</div><div class="v ${ukuran}" data-nilai>${v}</div>${p.sub ? html`<div class="redup">${p.sub}</div>` : nothing}`;
  }
}

// ---------------------------------------------------------------- StatusBadge
export const StatusBadgeApi = {
  name: 'StatusBadge',
  schema: z.object({
    value: DynamicStringSchema.describe('Status mentah, mis. "running", "exited", "ok", "crit". Warna dipilih otomatis.'),
    label: DynamicStringSchema.describe('Teks yang ditampilkan; default = value.').optional(),
  }).strict().describe('Lencana status berwarna: hijau (ok/running/healthy/up), kuning (warn/paused/restarting), merah (crit/exited/dead/down/unhealthy).'),
};
class LayarStatusBadge extends A2uiLitElement {
  static tagName = 'layar-status-badge';
  static styles = [gayaDasar, css`:host{display:inline-block}`];
  render() {
    const p = this.controller?.props; if (!p) return nothing;
    return html`<span class="lencana ${kelasStatus(p.value)}">${p.label ?? p.value ?? '–'}</span>`;
  }
}

// ---------------------------------------------------------------- Table
const KolomSchema = z.object({
  key: z.string().describe('Nama field di tiap baris; boleh bertitik untuk field bersarang, mis. "mem.used".'),
  label: z.string().describe('Judul kolom.'),
  format: FORMAT.optional(),
  align: z.enum(['left', 'right']).optional(),
}).strict();
export const TableApi = {
  name: 'Table',
  schema: z.object({
    rows: DynamicValueSchema.describe('Array objek baris, biasanya {"@path": "/x/json/items"}.'),
    columns: z.array(KolomSchema).min(1).max(12).describe('Kolom yang ditampilkan, berurutan.'),
    sortBy: z.string().describe('Field untuk mengurutkan (default: urutan asli).').optional(),
    descending: z.boolean().describe('Urut menurun (default true bila sortBy diisi).').optional(),
    limit: z.number().int().min(1).max(500).describe('Jumlah baris maksimum (default 50).').optional(),
    emptyText: z.string().describe('Teks bila tidak ada baris.').optional(),
  }).strict().describe('Tabel data dari array; bisa diurutkan dan dibatasi. Pengguna bisa klik judul kolom untuk mengurutkan ulang.'),
};
class LayarTable extends A2uiLitElement {
  static tagName = 'layar-table';
  static properties = {_urut: {state: true}};
  static styles = [gayaDasar, css`
    .bungkus{overflow:auto;max-height:var(--k-tabel-tinggi,420px)}
    table{border-collapse:collapse;width:100%;font-variant-numeric:tabular-nums}
    th,td{padding:5px 8px;border-bottom:1px solid var(--k-garis,#e5e7eb);text-align:left;white-space:nowrap}
    th{position:sticky;top:0;background:var(--k-kartu,#fff);font-weight:600;font-size:12px;cursor:pointer;user-select:none}
    td.r,th.r{text-align:right}
    tr:hover td{background:color-mix(in srgb,var(--k-garis,#e5e7eb) 40%,transparent)}`];
  render() {
    const p = this.controller?.props; if (!p) return nothing;
    let rows = Array.isArray(p.rows) ? p.rows.slice() : [];
    const urut = this._urut ?? (p.sortBy ? {key: p.sortBy, desc: p.descending ?? true} : null);
    if (urut) {
      rows.sort((a, b) => {
        const x = getPath(a, urut.key), y = getPath(b, urut.key);
        const nx = Number(x), ny = Number(y);
        const c = Number.isFinite(nx) && Number.isFinite(ny) ? nx - ny : String(x ?? '').localeCompare(String(y ?? ''), 'id');
        return urut.desc ? -c : c;
      });
    }
    rows = rows.slice(0, p.limit ?? 50);
    const kanan = c => c.align === 'right' || (!c.align && ['number', 'percent', 'bytes', 'mib', 'duration'].includes(c.format));
    const klik = c => { this._urut = {key: c.key, desc: urut?.key === c.key ? !urut.desc : true}; };
    if (!rows.length) return html`<div class="redup">${p.emptyText ?? 'Tidak ada data.'}</div>`;
    return html`<div class="bungkus"><table><thead><tr>${p.columns.map(c => html`<th class=${kanan(c) ? 'r' : ''} @click=${() => klik(c)}>${c.label}${urut?.key === c.key ? (urut.desc ? ' ▾' : ' ▴') : ''}</th>`)}</tr></thead>
      <tbody>${rows.map(r => html`<tr>${p.columns.map(c => {
        const v = getPath(r, c.key);
        return html`<td class=${kanan(c) ? 'r' : ''}>${c.format === 'status' ? html`<span class="lencana ${kelasStatus(v)}">${v ?? '–'}</span>` : formatNilai(v, c.format)}</td>`;
      })}</tr>`)}</tbody></table></div>`;
  }
}

// ---------------------------------------------------------------- TimeSeries (SVG murni)
const SeriSchema = z.object({
  key: z.string().describe('Field nilai di tiap titik.'),
  label: z.string().describe('Nama seri di legenda.'),
}).strict();
export const TimeSeriesApi = {
  name: 'TimeSeries',
  schema: z.object({
    points: DynamicValueSchema.describe('Array titik [{t: epoch_ms, <key>: angka, ...}], biasanya {"@path": "/riwayat/json/points"}.'),
    series: z.array(SeriSchema).min(1).max(6).describe('Seri yang digambar.'),
    unit: z.string().describe('Satuan sumbu Y.').optional(),
    format: FORMAT.optional(),
    min: z.number().describe('Batas bawah Y (default 0).').optional(),
    max: z.number().describe('Batas atas Y (default otomatis).').optional(),
    height: z.number().int().min(80).max(480).describe('Tinggi grafik px (default 160).').optional(),
  }).strict().describe('Grafik garis deret waktu (ringan, tanpa pustaka luar).'),
};
const WARNA = [1, 2, 3, 4, 5, 6].map(i => `var(--seri${i})`);
class LayarTimeSeries extends A2uiLitElement {
  static tagName = 'layar-time-series';
  static properties = {_lebar: {state: true}};
  connectedCallback() {
    super.connectedCallback();
    if (typeof ResizeObserver !== 'undefined') {
      this._ro = new ResizeObserver(e => { const w = Math.round(e[0].contentRect.width); if (w && Math.abs(w - (this._lebar ?? 0)) > 2) this._lebar = w; });
      this._ro.observe(this);
    }
  }
  disconnectedCallback() { super.disconnectedCallback(); this._ro?.disconnect(); }
  static styles = [gayaDasar, css`
    svg{display:block;max-width:100%}
    .leg{display:flex;flex-wrap:wrap;gap:4px 14px;font-size:12px;margin-top:4px}
    .leg i{display:inline-block;width:10px;height:3px;border-radius:2px;vertical-align:middle;margin-right:5px}
    text{font-size:10px;fill:var(--k-redup,#6b7280)}`];
  render() {
    const p = this.controller?.props; if (!p) return nothing;
    const pts = (Array.isArray(p.points) ? p.points : []).filter(x => Number.isFinite(Number(x?.t)));
    const H = p.height ?? 160, W = Math.max(200, this._lebar ?? 600), L = 44, R = 8, T = 8, B = 18;
    if (pts.length < 2) return html`<div class="redup" style="height:${H}px">Menunggu data…</div>`;
    const t0 = Number(pts[0].t), t1 = Number(pts[pts.length - 1].t);
    const semua = pts.flatMap(x => p.series.map(s => Number(getPath(x, s.key)))).filter(Number.isFinite);
    const ymin = p.min ?? Math.min(0, ...semua);
    let ymax = p.max ?? Math.max(...semua, ymin + 1); if (p.max == null) ymax = ymax * 1.08;
    const sx = t => L + (Number(t) - t0) / Math.max(1, t1 - t0) * (W - L - R);
    const sy = v => T + (1 - (v - ymin) / Math.max(1e-9, ymax - ymin)) * (H - T - B);
    const fy = v => (p.format ? formatNilai(v, p.format) : Number(v).toLocaleString('id-ID', {maximumFractionDigits: 1})) + (p.unit ?? '');
    const grid = [0, .5, 1].map(f => ymin + f * (ymax - ymin));
    const jam = t => new Date(t).toLocaleTimeString('id-ID', {hour: '2-digit', minute: '2-digit'});
    const terakhir = pts[pts.length - 1];
    return html`<svg viewBox="0 0 ${W} ${H}" width=${W} height=${H}>
      ${grid.map(g => svg`<line x1=${L} x2=${W - R} y1=${sy(g)} y2=${sy(g)} stroke="currentColor" stroke-opacity=".12"/>
        <text x=${L - 4} y=${sy(g) + 3} text-anchor="end">${fy(g)}</text>`)}
      <text x=${L} y=${H - 4}>${jam(t0)}</text><text x=${W - R} y=${H - 4} text-anchor="end">${jam(t1)}</text>
      ${p.series.map((s, i) => {
        const d = pts.map(x => [x.t, Number(getPath(x, s.key))]).filter(([, v]) => Number.isFinite(v))
          .map(([t, v], j) => `${j ? 'L' : 'M'}${sx(t).toFixed(1)},${sy(v).toFixed(1)}`).join('');
        return svg`<path d=${d} fill="none" style=${`stroke:${WARNA[i % WARNA.length]}`} stroke-width="1.8" vector-effect="non-scaling-stroke"/>`;
      })}
    </svg>
    <div class="leg">${p.series.map((s, i) => html`<span><i style="background:${WARNA[i % WARNA.length]}"></i>${s.label}: <b>${fy(getPath(terakhir, s.key))}</b></span>`)}</div>`;
  }
}

// ---------------------------------------------------------------- LogView
export const LogViewApi = {
  name: 'LogView',
  schema: z.object({
    text: DynamicStringSchema.describe('Teks log (baris dipisah \\n), biasanya {"@path": "/log/json/text"}.'),
    maxLines: z.number().int().min(1).max(500).describe('Baris terakhir yang ditampilkan (default 200).').optional(),
    height: z.number().int().min(80).max(800).describe('Tinggi px (default 280).').optional(),
  }).strict().describe('Penampil log monospace; hanya teks, tanpa HTML. Selalu menggulir ke bawah.'),
};
class LayarLogView extends A2uiLitElement {
  static tagName = 'layar-log-view';
  static styles = [gayaDasar, css`pre{margin:0;overflow:auto;background:#0f172a;color:#e2e8f0;padding:8px 10px;border-radius:6px;
    font:12px/1.45 ui-monospace,SFMono-Regular,Menlo,monospace;white-space:pre-wrap;word-break:break-all}`];
  updated() { const pre = this.renderRoot?.querySelector('pre'); if (pre) pre.scrollTop = pre.scrollHeight; }
  render() {
    const p = this.controller?.props; if (!p) return nothing;
    const baris = String(p.text ?? '').split('\n');
    return html`<pre style="height:${p.height ?? 280}px">${baris.slice(-(p.maxLines ?? 200)).join('\n')}</pre>`;
  }
}

// ---------------------------------------------------------------- katalog
const impl = (api, el) => ({...api, tagName: el.tagName, element: el});
export const KOMPONEN_KUSTOM = [
  impl(MeterApi, LayarMeter), impl(StatApi, LayarStat), impl(StatusBadgeApi, LayarStatusBadge),
  impl(TableApi, LayarTable), impl(TimeSeriesApi, LayarTimeSeries), impl(LogViewApi, LayarLogView),
];

// ---------------------------------------------------------------- fungsi
// Hanya karena ketukan (atau jadwal segar), tidak pernah karena sekadar digambar: isian yang berubah saat digambar berputar tanpa henti.
const sentuhan = (nama, about, schema, run) => createFunctionImplementation({name: nama, returnType: 'any', schema, description: about}, (args, c) => {
  if (c.isPassiveEvaluation) throw new Error(`${nama} hanya untuk action tombol atau segar, bukan untuk isi komponen.`);
  return run(args, c);
});
const Jalur = z.string().min(1).max(200);
const LANGSUNG = z.string().regex(/^\/langsung\/[A-Za-z0-9_]+$/, 'harus berbentuk /langsung/<nama>');
const PENUH = 1000;

let panggil = async () => { throw new Error('Tidak tersambung.'); };
export const sambungkan = f => { panggil = f; };

const FUNGSI = [
  sentuhan('ubahData', 'Mengisi data layar, misalnya {"/tab": "besok"}.', z.object({
    nilai: DynamicValueSchema.describe('Objek {jalur: nilai}. Jalur berawalan / dihitung dari akar, yang lain dari baris tempat tombolnya berada.'),
  }).strict(), ({nilai}, c) => {
    if (!nilai || typeof nilai !== 'object' || Array.isArray(nilai)) throw new Error('nilai harus objek {jalur: nilai}.');
    for (const [k, v] of Object.entries(nilai)) c.set(k, v && typeof v === 'object' ? structuredClone(v) : v);
  }),
  sentuhan('tambahBaris', 'Menambah satu baris di akhir daftar.', z.object({
    daftar: Jalur.describe('Jalur daftarnya, mis. "/barang".'),
    baris: DynamicValueSchema.describe('Isi baris, biasanya objek; nilainya boleh {"@path": ...}.'),
    wajib: DynamicStringSchema.describe('Bila kosong, tidak ada yang ditambah. Isi dengan jalur kolom isian supaya baris kosong tidak masuk.').optional(),
    kosongkan: Jalur.describe('Jalur teks yang dikosongkan sesudahnya, biasanya kolom isiannya.').optional(),
  }).strict(), (a, c) => {
    if ('wajib' in a && !String(a.wajib ?? '').trim()) return;
    const l = c.dataModel.get(a.daftar) ?? [];
    if (!Array.isArray(l)) throw new Error(a.daftar + ' bukan daftar.');
    if (l.length >= PENUH) throw new Error('Daftarnya penuh.');
    c.dataModel.set(a.daftar, [...l, structuredClone(a.baris)]);
    if (a.kosongkan) c.dataModel.set(a.kosongkan, '');
  }),
  sentuhan('hapusBaris', 'Menghapus baris tempat tombolnya berada. Hanya untuk tombol di dalam baris daftar (children bentuk {componentId, path}).', z.object({}).strict(), (_a, c) => {
    const m = /^(.*)\/(\d+)$/.exec(c.path ?? '');
    const l = m && c.dataModel.get(m[1]);
    if (!Array.isArray(l)) throw new Error('hapusBaris harus dipakai di dalam baris daftar.');
    c.dataModel.set(m[1], l.filter((_, i) => i !== Number(m[2])));
  }),
  sentuhan('hapusYangSelesai', 'Menghapus semua baris yang satu isiannya bernilai true.', z.object({daftar: Jalur, isian: z.string().describe('Nama isian, mis. "beres".')}).strict(), (a, c) => {
    const l = c.dataModel.get(a.daftar);
    if (Array.isArray(l)) c.dataModel.set(a.daftar, l.filter(x => x?.[a.isian] !== true));
  }),
  sentuhan('hitung', 'Menambah atau mengurangi sebuah angka.', z.object({ke: Jalur, tambah: z.number()}).strict(), (a, c) => {
    c.set(a.ke, (Number(c.dataModel.get(a.ke.startsWith('/') ? a.ke : `${c.path.replace(/\/$/, '')}/${a.ke}`)) || 0) + a.tambah);
  }),
  sentuhan('bacaHp', 'Keadaan HP: {baterai (persen), mengisi (benar/salah), simpanan_sisa, simpanan_total, memori_sisa, memori_total (byte)}.',
    z.object({ke: LANGSUNG}).strict(), async (a, c) => c.dataModel.set(a.ke, await panggil({apa: 'hp'}))),
  sentuhan('jalankanAlat', 'Menjalankan program buatanmu /voriella/alat/<alat> di ruangmu, paling lama 60 detik. Keluaran JSON-nya masuk ke jalur "ke"; yang bukan JSON menjadi {"teks": ...}.', z.object({
    alat: z.string().regex(/^[A-Za-z0-9][A-Za-z0-9_.-]{0,63}$/).describe('Nama berkasnya saja; harus bisa dijalankan (chmod +x).'),
    masukan: DynamicValueSchema.describe('Diterima program sebagai JSON di variabel lingkungan MASUKAN. Ini data, bisa berisi apa saja.').optional(),
    ke: LANGSUNG,
  }).strict(), async (a, c) => c.dataModel.set(a.ke, await panggil({apa: 'alat', alat: a.alat, masukan: a.masukan ?? null}))),
];

export const katalog = new Catalog(KATALOG, '1.0',
  [...[...basicCatalog.components.values()].filter(c => !DIBUANG.has(c.name)), ...KOMPONEN_KUSTOM],
  [...[...basicCatalog.functions.values()].filter(f => !DIBUANG.has(f.name)), ...FUNGSI]);
