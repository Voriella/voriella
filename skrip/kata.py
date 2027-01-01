#!/usr/bin/env python3
"""Semua kalimat tampilan di kode (Kata.t, Kata.f, dan tetapan yang diterjemahkan saat ditampilkan) harus ada di app/bahasa/en.json, dengan isian yang sama.
skrip/kata.py: memeriksa. skrip/kata.py kunci: menulis daftar kuncinya."""
import glob, json, re, sys
AKAR = __file__.rsplit('/', 2)[0] if '/' in __file__ else '..'
# Tetap berbahasa Indonesia di dalam kode, karena juga dipakai membandingkan; diterjemahkan oleh yang menampilkannya.
TETAPAN = ["Minta sesuatu", "Sedang berpikir", "Sedang bekerja", "Menunggu kamu", "Menghentikan", "Tiada", "Terhenti", "Layanan AI macet, mencoba lagi", "Menyalakan ruang kerjanya",
    "Izinkan", "Ganti", "Bunuh", "Hapus", "Buka", "Pasang", "Cari", "Jalankan", "Hentikan", "Ketuk", "Tekan", "gagal", "selesai", "Dihentikan.", "ditolak", "dihentikan", "Mulai", "Hasil rakit titik ini tidak ada. Minta dirakit lagi.",
    "Titik yang sedang dipakai tidak bisa dihapus. Pakai yang lain dulu.", "Titik ini masih punya anak. Hapus anaknya dulu."]
S = r'"(?:[^"\\]|\\.)*"'
def kunci():
    k = set(TETAPAN)
    for f in glob.glob(AKAR + '/app/src/id/voriella/voriella/*.java'):
        s = open(f).read()
        for m in re.finditer(r'Kata\.[tf]\((%s(?:\s*\+\s*%s)*)' % (S, S), s): k.add(json.loads('"' + ''.join(x[1:-1] for x in re.findall(S, m.group(1))) + '"'))
        for m in re.finditer(r'(?:LIMIT|ENDED|STUCK|LOOPS|BUSY|ASKS)\s*=\s*((?:%s|\s|\+|AsistenAgen\.NAME)+)' % S, s):
            k.add(json.loads('"' + ''.join('Voriella' if x == 'AsistenAgen.NAME' else x[1:-1] for x in re.findall(S + r'|AsistenAgen\.NAME', m.group(1))) + '"'))
    return {x for x in k if not x.startswith('[ -e ')}  # LIMIT di AsistenDiri: perintah
if __name__ == '__main__':
    k = kunci()
    if sys.argv[1:] == ['kunci']:
        print(json.dumps(sorted(k), ensure_ascii=False, indent=0)); sys.exit()
    en = json.load(open(AKAR + '/app/bahasa/en.json'))['kata']; isian = lambda s: sorted(re.findall(r'\{\d\}', s)); salah = 0
    for x in sorted(k - set(en)): print('BELUM ADA', json.dumps(x, ensure_ascii=False)); salah += 1
    for x in sorted(set(en) - k): print('TIDAK DIPAKAI', json.dumps(x, ensure_ascii=False)); salah += 1
    for x in sorted(k & set(en)):
        if isian(x) != isian(en[x]) or not en[x].strip() or x[:1].isspace() != en[x][:1].isspace() or x[-1:].isspace() != en[x][-1:].isspace(): print('ISIAN BEDA', x, '|', en[x]); salah += 1
    print('kata: %d kalimat, %s' % (len(k), 'LULUS' if not salah else '%d GAGAL' % salah)); sys.exit(bool(salah))
