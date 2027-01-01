#!/usr/bin/env python3
"""Mengubah karakter/asli/*/*.gif menjadi lembar PNG 8 bingkai di app/karakter, dan waktunya di waktu.txt."""
import sys
from pathlib import Path
from PIL import Image, ImageChops
SINI = Path(__file__).parent
KELUAR = Path(sys.argv[1]) if len(sys.argv) > 1 else SINI.parent / 'app/karakter'
SISI = 256


def bingkai(p):
    g = Image.open(p)
    f, d = [], []
    for k in range(g.n_frames):
        g.seek(k)
        f.append(g.convert('RGBA').copy())
        d.append(g.info['duration'])
    return f, d


def satu_jambul(f):
    """roh/koding: bingkai genap punya jambul kedua di kiri. Bagian di atas tudung diambil dari bingkai pertama."""
    acuan = f[0]
    for k in (1, 3, 5, 7):
        x = f[k]
        # geser yang paling cocok, diukur pada jambul kanan yang benar
        kotak = (138, 30, 180, 76)
        def beda(g):
            a = acuan.crop((kotak[0] - g[0], kotak[1] - g[1], kotak[2] - g[0], kotak[3] - g[1]))
            return sum(ImageChops.difference(a, x.crop(kotak)).convert('L').histogram()[40:])
        gx, gy = min(((i, j) for i in range(-8, 9) for j in range(-8, 9)), key=beda)
        batas = 78
        atas = acuan.transform(acuan.size, Image.AFFINE, (1, 0, -gx, 0, 1, -gy)).crop((84, 0, 190, batas))
        x.paste(atas, (84, 0))
        print('koding', k + 1, 'geser', gx, gy)
    return f


def bersih(x):
    """manusia/*: sisa latar abu-abu di celah rambut dan jubah, baik yang menempel pada bagian tembus pandang maupun yang terkurung garis."""
    p = x.load()

    def abu(i, j):
        # Hanya dua celah di samping jubah: warna serupa juga ada di tepi mata dan lengan.
        if not (165 <= j < 206 and (74 <= i < 108 or 152 <= i < 188)):
            return False
        r, g, b, a = p[i, j]
        return a and max(r, g, b) - min(r, g, b) < 50 and 85 < max(r, g, b) < 200 and b > g and r - b < 25

    lihat, buang = set(), 0
    for j in range(100, SISI):
        for i in range(SISI):
            if (i, j) in lihat or not abu(i, j):
                continue
            petak, antre = [], [(i, j)]
            lihat.add((i, j))
            while antre:
                u, v = antre.pop()
                petak.append((u, v))
                for q in ((u + 1, v), (u - 1, v), (u, v + 1), (u, v - 1)):
                    if not (0 <= q[0] < SISI and 0 <= q[1] < SISI) or q in lihat:
                        continue
                    if abu(*q):
                        lihat.add(q)
                        antre.append(q)
            if len(petak) > 5:
                for q in petak:
                    p[q] = (0, 0, 0, 0)
                buang += len(petak)
    return buang


KELUAR.mkdir(parents=True, exist_ok=True)
waktu = []
for w in ('roh', 'manusia'):
    for p in sorted((SINI / 'asli' / w).glob('*.gif')):
        f, d = bingkai(p)
        assert len(f) == 8 and f[0].size == (SISI, SISI), p
        if (w, p.stem) == ('roh', 'koding'):
            f = satu_jambul(f)
        if w == 'manusia':
            print(p.stem, 'dibersihkan', [bersih(x) for x in f])
        o = Image.new('RGBA', (SISI * 8, SISI))
        for k, x in enumerate(f):
            o.paste(x, (k * SISI, 0))
        o.quantize(255, method=Image.Quantize.FASTOCTREE, dither=Image.Dither.NONE).save(KELUAR / f'{w}_{p.stem}.png', optimize=True)
        waktu.append(f'{w}_{p.stem} ' + ' '.join(map(str, d)))
(KELUAR / 'waktu.txt').write_text('\n'.join(waktu) + '\n')
