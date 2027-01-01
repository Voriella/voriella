// Layar yang sudah jadi, di browser, dengan aplikasi tiruan. Gambar di bangun/layar.
import {createRequire} from 'node:module';
import {readFileSync, mkdirSync, readdirSync} from 'node:fs';
const {chromium} = createRequire('/usr/local/lib/node_modules/')('playwright');
import {CONTOH, CONTOH_HP} from './panduan.js';
const isi = readFileSync('/src/app/layar/layar.html', 'utf8');
const G = '/src/bangun/layar'; mkdirSync(G, {recursive: true});
const d = readdirSync('/ms').filter(x => x.startsWith('chromium_headless_shell')).sort().pop();
const exe = readdirSync('/ms/' + d, {recursive: true}).find(x => /(^|\/)(chrome-)?headless[-_]shell$/.test(x));
const b = await chromium.launch({executablePath: `/ms/${d}/${exe}`, args: ['--no-sandbox']});
let salah = 0;
const ok = (apa, ya, lagi = '') => { console.log((ya ? 'ok    ' : 'GAGAL ') + apa + (ya ? '' : '  ' + JSON.stringify(lagi).slice(0, 700))); if (!ya) salah++; };

async function halaman() {
  const p = await b.newPage({viewport: {width: 360, height: 740}, deviceScaleFactor: 2});
  p.setDefaultTimeout(5000);
  p.konsol = []; p.minta = [];
  p.on('console', m => { if (['error', 'warning'].includes(m.type())) p.konsol.push(m.text().slice(0, 300)); });
  p.on('request', r => { if (!r.url().startsWith('data:') && !r.url().startsWith('about:')) p.minta.push(r.url()); });
  await p.addInitScript(() => {
    window.kiriman = [];
    window.Aplikasi = {kirim(s) {
      const o = JSON.parse(s); window.kiriman.push(o);
      if (o.t === 'panggil' && !window.diam) setTimeout(() => window.layar.hasil(o.id, o.apa === 'hp' ? {nilai: {baterai: 81, mengisi: false, memori_sisa: 2.5 * 2 ** 30}} : o.alat === 'rusak' ? {galat: 'Alat rusak.'} : {nilai: {masukan: o.masukan, titik: [{t: 1, a: 3}, {t: 60000, a: 5}, {t: 120000, a: 4}]}}), 20);
    }};
  });
  await p.goto('about:blank');
  await p.setContent(isi, {waitUntil: 'load'});
  return p;
}
const kiriman = (p, t) => p.evaluate(t => window.kiriman.filter(x => x.t === t), t);
const buka = async (p, x) => { await p.evaluate(x => { window.kiriman = []; window.layar.buka(x); }, x); await p.waitForTimeout(250); };
const periksa = async (p, x) => { await buka(p, {...x, periksa: true}); await p.waitForTimeout(450); return (await kiriman(p, 'diperiksa'))[0]; };

await Promise.all([
  (async () => {
    const p = await halaman();
    ok('siap', await p.evaluate(() => window.kiriman[0]?.t === 'siap'));
    await buka(p, {...CONTOH});
    ok('daftar tergambar', await p.getByText('Beras').isVisible() && await p.getByText('Tambah', {exact: true}).isVisible());
    await p.screenshot({path: G + '/belanja.png'});
    await p.getByRole('textbox').fill('Susu <b>x</b>');
    await p.getByText('Tambah', {exact: true}).click();
    await p.waitForTimeout(700);
    let s = (await kiriman(p, 'simpan')).pop();
    ok('tambah baris: tersimpan, isian kosong lagi', s?.data.barang.length === 3 && s.data.barang[2].nama === 'Susu <b>x</b>' && s.data.baru === '', s);
    ok('teks pengguna tidak menjadi HTML', await p.getByText('Susu <b>x</b>').count() === 1);
    await p.getByText('Tambah', {exact: true}).click();
    await p.waitForTimeout(500);
    ok('baris kosong tidak masuk', (await p.getByRole('checkbox').count()) === 3);
    await p.getByRole('checkbox').first().click();
    await p.waitForTimeout(600);
    s = (await kiriman(p, 'simpan')).pop();
    ok('centang tersimpan', s?.data.barang[0].beres === true, s);
    await p.getByRole('button', {name: 'Hapus'}).nth(2).click();
    await p.waitForTimeout(600);
    s = (await kiriman(p, 'simpan')).pop();
    ok('hapus baris yang benar', s?.data.barang.map(x => x.nama).join() === 'Beras,Telur', s);
    await p.getByText('Buang yang sudah').click();
    await p.waitForTimeout(600);
    s = (await kiriman(p, 'simpan')).pop();
    ok('buang yang selesai', s?.data.barang.length === 0, s);
    ok('belum ada yang dikirim ke model', (await kiriman(p, 'aksi')).length === 0);
    await p.getByText('Minta saran').click();
    await p.waitForTimeout(200);
    const a = await kiriman(p, 'aksi');
    ok('tombol event terkirim sekali dengan datanya', a.length === 1 && a[0].nama === 'saran' && a[0].pesan.startsWith('Sarankan') && Array.isArray(a[0].rincian.barang), a);
    ok('tanpa jaringan', p.minta.length === 0, p.minta);
    ok('konsol bersih', p.konsol.length === 0, p.konsol);
  })(),
  (async () => {
    const p = await halaman();
    await buka(p, CONTOH_HP);
    await p.waitForTimeout(200);
    ok('keadaan HP tergambar', await p.getByText('81%').isVisible() && await p.getByText('2,5 GiB').isVisible());
    await p.waitForTimeout(600);
    const s = (await kiriman(p, 'simpan')).pop();
    ok('data langsung tidak disimpan', !s || !('langsung' in s.data), s);
    await buka(p, {data: {tab: 0, kota: 'Bandung'}, segar: [{setiap: 0, panggil: {'@call': 'jalankanAlat', args: {alat: 'cuaca', masukan: {'@path': '/kota'}, ke: '/langsung/c'}}}, {setiap: 0, panggil: {'@call': 'jalankanAlat', args: {alat: 'rusak', ke: '/langsung/r'}}}],
      komponen: [{id: 'root', component: 'Column', children: ['a', 'b', 't', 'i', 'g']}, {id: 'a', component: 'Text', text: {'@call': 'formatString', args: {value: 'Kota ${/langsung/c/masukan}'}}},
        {id: 'b', component: 'Slider', label: 'Suhu', min: 0, max: 10, value: {'@path': '/tab'}}, {id: 't', component: 'Table', rows: {'@path': '/langsung/c/titik'}, columns: [{key: 'a', label: 'Nilai', format: 'number'}]},
        {id: 'i', component: 'Row', children: ['i1', 'i2', 'i3']}, {id: 'i1', component: 'Icon', name: 'shoppingCart'}, {id: 'i2', component: 'Icon', name: 'favoriteOff'}, {id: 'i3', component: 'StatusBadge', value: 'running', label: 'Jalan'},
        {id: 'g', component: 'TimeSeries', points: {'@path': '/langsung/c/titik'}, series: [{key: 'a', label: 'Suhu'}]}]});
    await p.waitForTimeout(300);
    ok('alat menerima masukan dan hasilnya tampil', await p.getByText('Kota Bandung').isVisible());
    ok('galat alat tampil ke pengguna', await p.getByText('Alat rusak.').isVisible());
    const lebar = await p.evaluate(() => { const o = []; const w = n => n.querySelectorAll('*').forEach(e => { if (e.matches('i.material-icons')) o.push(e.getBoundingClientRect().width, e.scrollWidth); if (e.shadowRoot) w(e.shadowRoot); }); w(document); return o; });
    ok('ikon tergambar, bukan namanya', lebar.length === 4 && lebar.every(x => x <= 25), lebar);
    await p.screenshot({path: G + '/campur.png'});
    ok('tidak meluber ke samping', await p.evaluate(() => document.documentElement.scrollWidth <= innerWidth));
  })(),
  (async () => {
    const p = await halaman();
    const T = (id, x) => ({id, component: 'Text', text: x});
    for (const [n, c] of [['belanja', CONTOH], ['hp', CONTOH_HP]]) { const r = await periksa(p, c); ok('contoh panduan lolos: ' + n, r?.galat.length === 0 && r.teks.length > 5, r); }
    ok('memeriksa tidak menyimpan atau memanggil apa pun', (await kiriman(p, 'simpan')).length + (await kiriman(p, 'panggil')).length === 0);
    const buruk = {
      'komponen tidak dikenal': {komponen: [{id: 'root', component: 'Image', url: 'https://x.invalid/a.png'}]},
      'isian asing': {komponen: [{...T('root', 'a'), warna: 'merah'}]},
      'anak tidak ada': {komponen: [{id: 'root', component: 'Column', children: ['hilang']}]},
      'tombol ikon tanpa nama': {komponen: [{id: 'root', component: 'Button', child: 'i', action: {event: {name: 'a'}}}, {id: 'i', component: 'Icon', name: 'close'}]},
      'kolom sandi': {komponen: [{id: 'root', component: 'TextField', label: 'Sandi', variant: 'obscured', value: {'@path': '/a'}}]},
      'tanpa root': {komponen: [T('a', 'a')]},
      'fungsi tidak dikenal': {komponen: [{id: 'root', component: 'Text', text: {'@call': 'openUrl', args: {url: 'https://x.invalid'}}}]},
      'fungsi pengubah saat digambar': {komponen: [{id: 'root', component: 'Text', text: {'@call': 'hitung', args: {ke: '/a', tambah: 1}}}]},
      'isian fungsi tombol salah': {komponen: [{id: 'root', component: 'Button', child: 't', action: {functionCall: {'@call': 'hitung', args: {ke: '/a', kali: 2}}}}, T('t', 'a')]},
      'segar terlalu sering': {komponen: [T('root', 'a')], segar: [{setiap: 4, panggil: {'@call': 'jalankanAlat', args: {alat: 'a', ke: '/langsung/a'}}}]},
      'segar fungsi lain': {komponen: [T('root', 'a')], segar: [{setiap: 5, panggil: {'@call': 'hitung', args: {ke: '/a', tambah: 1}}}]},
      'nama alat keluar folder': {komponen: [T('root', 'a')], segar: [{setiap: 0, panggil: {'@call': 'jalankanAlat', args: {alat: '../../bin/sh', ke: '/langsung/a'}}}]},
      'data langsung ditulis sendiri': {komponen: [T('root', 'a')], data: {langsung: {a: 1}}},
    };
    for (const [n, c] of Object.entries(buruk)) { const r = await periksa(p, c); ok('ditolak: ' + n, r?.galat.length > 0, r); if (r?.galat[0]) console.log('        ' + r.galat[0].replace(/\s+/g, ' ').slice(0, 170)); }
    await buka(p, {komponen: [T('root', 'Lihat [ini](https://x.invalid/a) <img src=https://x.invalid/b> <script>window.jebol=1</script>')]});
    ok('Markdown tidak bisa memuat gambar atau skrip', await p.evaluate(() => !window.jebol) && p.minta.length === 0, p.minta);
    const jalan = await p.evaluate(() => { try { const s = document.createElement('script'); s.textContent = 'window.jebol=1'; document.body.append(s); } catch {} return new Promise(r => setTimeout(() => { try { (0, eval)('window.jebol=2'); } catch {} r(); }, 0)).then(() => fetch('https://x.invalid/').then(() => 'jaringan', () => window.jebol ?? 'aman')); });
    ok('CSP menahan skrip sisipan, eval, dan jaringan', jalan === 'aman', jalan);
  })(),
]);
await b.close();
console.log(salah ? salah + ' GAGAL' : 'SEMUA LULUS');
process.exit(salah ? 1 : 0);
