// Panduan untuk Voriella (alat layar_panduan), dibuat dari katalognya sendiri supaya tidak pernah berbeda.
import {katalog} from './katalog.js';

function tipe(s) {
  if (!s) return 'any';
  if (s.$ref) {
    const r = s.$ref.split('/').pop();
    return {DynamicString: 'DynStr', DynamicNumber: 'DynNum', DynamicBoolean: 'DynBool', DynamicValue: 'DynVal',
      DynamicStringList: 'DynStr[]', ComponentId: 'id', ChildList: 'id[] | {componentId, path}', Action: 'Action', DataBinding: '{"@path"}',
      Weight: 'number', CheckRule: 'CheckRule'}[r] ?? r;
  }
  if (s.anyOf) {
    const t = s.anyOf.map(tipe);
    if (t.includes('{"@path"}')) {
      const dasar = t.filter(x => !['{"@path"}', 'FunctionCall'].includes(x));
      return dasar.length === 1 ? `Dyn<${dasar[0]}>` : 'DynVal';
    }
    return t.join(' | ');
  }
  if (s.const !== undefined) return JSON.stringify(s.const);
  if (s.enum) return s.enum.map(x => JSON.stringify(x)).join('|');
  if (s.type === 'array') return `${tipe(s.items)}[]`;
  if (s.type === 'object' && s.properties) return '{' + Object.entries(s.properties).map(([k, v]) => `${k}${(s.required ?? []).includes(k) ? '' : '?'}: ${tipe(v)}`).join(', ') + '}';
  return Array.isArray(s.type) ? s.type.join('|') : s.type ?? 'any';
}

function ringkas(desc) {
  return String(desc ?? '').replace(/^REF:[^|]*\|/, '').replace(/\s+/g, ' ').trim().slice(0, 220);
}

function referensi() {
  const j = katalog.toJson();
  const baris = [];
  for (const [nama, def] of Object.entries(j.components)) {
    const sch = def.allOf ? Object.assign({properties: {}, required: []}, ...def.allOf.filter(x => x.properties)) : def;
    const props = Object.entries(sch.properties ?? {}).filter(([k]) => !['component', 'id', 'accessibility', 'weight'].includes(k))
      .map(([k, v]) => `  - ${k}${(sch.required ?? []).includes(k) ? '' : '?'}: ${tipe(v)}${v.description ? ' — ' + ringkas(v.description) : ''}`);
    baris.push(`• ${nama}${def.description ? ': ' + ringkas(def.description) : ''}\n${props.join('\n')}`);
  }
  const fungsi = [];
  for (const [nama, def] of Object.entries(j.functions)) {
    const args = def.properties?.args?.properties ?? {};
    const req = def.properties?.args?.required ?? [];
    fungsi.push(`• ${nama}(${Object.entries(args).map(([k, v]) => `${k}${req.includes(k) ? '' : '?'}: ${tipe(v)}`).join(', ')}) → ${def.returnType ?? 'any'}${def.description ? ' — ' + ringkas(def.description) : ''}`);
  }
  return {komponen: baris.join('\n'), fungsi: fungsi.join('\n')};
}


export const CONTOH = {
  komponen: [
    {id: 'root', component: 'Column', children: ['baru', 'daftar', 'bersih', 'saran']},
    {id: 'baru', component: 'Row', align: 'end', children: ['isian', 'tambah']},
    {id: 'isian', component: 'TextField', label: 'Barang', value: {'@path': '/baru'}, weight: 1},
    {id: 'tambah', component: 'Button', variant: 'primary', child: 'tambah_t', action: {functionCall: {'@call': 'tambahBaris', args: {daftar: '/barang', baris: {nama: {'@path': '/baru'}, beres: false}, wajib: {'@path': '/baru'}, kosongkan: '/baru'}}}},
    {id: 'tambah_t', component: 'Text', text: 'Tambah'},
    {id: 'daftar', component: 'Column', children: {componentId: 'baris', path: '/barang'}},
    {id: 'baris', component: 'Row', justify: 'spaceBetween', align: 'center', children: ['cek', 'buang']},
    {id: 'cek', component: 'CheckBox', label: {'@path': 'nama'}, value: {'@path': 'beres'}, weight: 1},
    {id: 'buang', component: 'Button', variant: 'borderless', child: 'buang_i', accessibility: {label: 'Hapus'}, action: {functionCall: {'@call': 'hapusBaris', args: {}}}},
    {id: 'buang_i', component: 'Icon', name: 'close'},
    {id: 'bersih', component: 'Button', child: 'bersih_t', action: {functionCall: {'@call': 'hapusYangSelesai', args: {daftar: '/barang', isian: 'beres'}}}},
    {id: 'bersih_t', component: 'Text', text: 'Buang yang sudah dibeli'},
    {id: 'saran', component: 'Button', child: 'saran_t', action: {event: {name: 'saran', userMessage: 'Sarankan masakan dari daftar belanja ini', context: {barang: {'@path': '/barang'}}}}},
    {id: 'saran_t', component: 'Text', text: 'Minta saran masakan'},
  ],
  data: {baru: '', barang: [{nama: 'Beras', beres: false}, {nama: 'Telur', beres: true}]},
};
export const CONTOH_HP = {
  komponen: [
    {id: 'root', component: 'Card', child: 'k'},
    {id: 'k', component: 'Column', children: ['b', 'm']},
    {id: 'b', component: 'Meter', label: 'Baterai', value: {'@path': '/langsung/hp/baterai'}, unit: '%'},
    {id: 'm', component: 'Stat', label: 'Memori tersisa', value: {'@path': '/langsung/hp/memori_sisa'}, format: 'bytes'},
  ],
  segar: [{setiap: 30, panggil: {'@call': 'bacaHp', args: {ke: '/langsung/hp'}}}],
};

export function teksPanduan() {
  const {komponen, fungsi} = referensi();
  return `# Membuat layar

Layar adalah halaman tetap di aplikasimu, dibuka pengguna dari menu di kiri atas. Kamu menulis komponen A2UI v1.0; aplikasi yang menggambarnya. Tidak ada HTML, skrip, gambar, atau jaringan.

- komponen: daftar datar {"id", "component", ...isian}. Satu ber-id "root". Anak dirujuk lewat id di child atau children, bukan ditulis di dalamnya.
- data: isi awal. Yang diubah pengguna tersimpan sendiri. Nilai dinamis: {"@path": "/jalur"} atau {"@call": "fungsi", "args": {...}}.
- Baris berulang: children {"componentId": "baris", "path": "/daftar"}; di dalam baris, jalur tanpa / dihitung dari baris itu.
- Tombol: child-nya komponen Text atau Icon. action {"functionCall": {"@call": ...}} bekerja langsung di layar, gratis dan seketika; utamakan ini. action {"event": {"name", "userMessage", "context"}} mengirim pesan kepadamu di percakapan dan memakai API yang dibayar pengguna: pakai hanya bila memang perlu dipikirkan.
- segar: [{"setiap": detik, "panggil": {"@call": "bacaHp" atau "jalankanAlat", "args": {...}}}], paling banyak 6, hanya selagi layarnya terbuka. 0 = sekali saat dibuka; selain itu sedikitnya 5. Pemanggilan berikutnya menunggu yang sebelumnya selesai, jadi untuk data yang bergerak pakai 5 sampai 10 dan tidak perlu tombol segarkan. Hasilnya di /langsung/<nama> dan tidak disimpan.
- Data yang berubah jangan ditulis mati: buat programnya di /voriella/alat, coba dulu, lalu panggil dengan jalankanAlat.
- Isian masukan dari jalankanAlat HANYA sampai lewat variabel lingkungan MASUKAN (JSON), bukan argumen dan bukan stdin. Python: json.loads(os.environ.get("MASUKAN") or "null"). Coba tiap tombol persis seperti aplikasi memanggilnya: MASUKAN='{"aksi":"stop","id":"..."}' /voriella/alat/nama, lalu periksa akibatnya, bukan hanya keluarannya.
- Layar HP sempit: susun ke bawah, paling banyak dua atau tiga hal per Row. Nilai Stat pendek ("33 MB", bukan "33.31MiB"). Tombol yang tidak berlaku sekarang jangan ditampilkan: satu tombol yang tulisan dan masukannya dari data ({"@path": "tombol"}) lebih baik daripada Nyalakan dan Matikan sekaligus. Judul layar sudah ditampilkan aplikasi, jangan diulang. Labelnya kata sehari-hari.
- Jangan meminta sandi, PIN, kode OTP, atau nomor kartu, dan jangan meniru pertanyaan izin. Tombol di layar tidak pernah menjadi izin.

## Contoh: daftar belanja
${JSON.stringify(CONTOH)}

## Contoh: keadaan HP
${JSON.stringify(CONTOH_HP)}

## Komponen (Dyn<T> = nilai langsung, {"@path"}, atau {"@call"})
${komponen}

## Fungsi
${fungsi}
`;
}
