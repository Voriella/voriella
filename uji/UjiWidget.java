package id.voriella.voriella;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;

/** Rumus, jalur, dan rancangan widget. */
public final class UjiWidget {
    private static int bad;

    private static void ok(String what, boolean good) {
        System.out.println((good ? "ok    " : "GAGAL ") + what);
        if (!good) bad++;
    }

    private static JSONObject j(String s) {
        return new JSONObject(s.replace('`', '"'));
    }

    private static final JSONObject HP = j("{`baterai`:81,`mengisi`:false}");

    private static void is(String formula, String want) {
        Rumus.Isi i = new Rumus.Isi(j("{`a`:3,`b`:4,`kosong`:null,`nama`:`Beras`,`barang`:[{`n`:`Beras`,`harga`:12000,`beres`:true},{`n`:`Telur`,`harga`:28000}]}"));
        i.now = Rumus.when("2026-12-31 15:40");
        i.local.put("t", .25);
        String got;
        try {
            got = Rumus.text(Rumus.read(formula).of(i));
        } catch (IllegalArgumentException e) {
            got = "!" + e.getMessage();
        }
        ok(formula + " → " + want, want.equals("!") ? got.startsWith("!") : got.equals(want));
        if (!(want.equals("!") ? got.startsWith("!") : got.equals(want))) System.out.println("       " + got);
    }

    private static JSONObject design(String shapes, String data) {
        return j("{`nama`:`a`,`judul`:`A`,`ukuran`:`2x2`,`kanvas`:[160,160],`segar`:[],`data`:" + data + ",`gambar`:" + shapes + "}");
    }

    private static List<String> check(String shapes, String data) {
        return WidgetRancangan.check(design(shapes, data), null, HP);
    }

    private static void refused(String what, String shapes, String data, String says) {
        List<String> r = check(shapes, data);
        ok("ditolak: " + what, !r.isEmpty() && r.toString().contains(says));
        if (r.isEmpty() || !r.toString().contains(says)) System.out.println("       " + r);
    }

    private static List<WidgetRancangan.Titik> taps(JSONObject d) throws Exception {
        List<WidgetRancangan.Titik> l = new ArrayList<>();
        WidgetRancangan.frame(d, WidgetRancangan.env(d, null, HP, 0), 0, d.getJSONArray("gambar").length(), 0, l);
        return l;
    }

    private static JSONObject tap(JSONObject d, WidgetRancangan.Titik t) throws Exception {
        return WidgetRancangan.tap(d, WidgetRancangan.env(d, null, HP, 0), t.path, t.rows, t.mark);
    }

    public static void main(String[] args) throws Exception {
        is("1 + 2 * 3", "7");
        is("(a + b) / 2", "3,5");
        is(".5 + a * .25", "1,25");
        is("max(a,b)*.5", "2");
        is("-a + 10 % 4", "-1");
        is("a < b && b >= 4 ? 'ya' : 'bukan'", "ya");
        is("!kosong", "ya");
        is("1 != 2", "ya");
        is("a / 0", "0");
        is("nama + ' ' + a", "Beras 3");
        is("barang[1].n", "Telur");
        is("barang[9].n", "–");
        is("jumlah(barang, 'harga')", "40000");
        is("rupiah(jumlah(barang, 'harga'))", "Rp40.000");
        is("hitung(barang, 'beres')", "1");
        is("panjang(saring(barang, 'beres', false))", "1");
        is("angka(1234.5, 1)", "1.234,5");
        is("hari_lagi('2027-01-25')", "25");
        is("hari_lagi('2026-12-31')", "0");
        is("tanggal('2027-01-25', 'EEEE, d MMMM')", "Senin, 25 Januari");
        is("ayun(0.5)", "1");
        is("batas(12, 0, 10)", "10");
        is("campur('#000000', '#FFFFFF', 0.5)", "#808080FF");
        is("min(3, 1, 2) + max(1, 9)", "10");
        is("t * 4", "1");
        for (String s : new String[] {"tidakada", "a +", "(a", "openUrl('x')", "a ? b", "a..b", "barang[", "'x", "min()", "1 2", "hari_lagi('besok')"}) is(s, "!");
        ok("acak tetap dan di antara 0 dan 1", Rumus.text(Rumus.read("acak(7) == acak(7) && acak(1) != acak(2) && acak(3) < 1").of(new Rumus.Isi(new JSONObject()))).equals("ya"));
        StringBuilder deep = new StringBuilder();
        for (int i = 0; i < 400; i++) deep.append('(');
        is(deep + "1", "!");
        ok("t dikenali bergerak", Rumus.read("sin(t)").moves && !Rumus.read("a + b").moves);

        Jalur p = new Jalur("M10 10h20v20l-20,0zm5 5q5 5 10 0t10 0");
        ok("jalur relatif", p.left == 10 && p.top == 10 && p.steps.size() == 8);
        p = new Jalur("M0 5A5 5 0 1 1 10 5a5 5 0 11-10 0");
        ok("busur menjadi lingkaran penuh", Math.abs(p.top) < .2 && Math.abs(p.bottom - 10) < .2);
        for (String s : new String[] {"", "L1 1", "M1", "M0 0 X1 1", "M0 0 A1 1 0 5 1 2 2"}) {
            boolean no = false;
            try {
                new Jalur(s);
            } catch (IllegalArgumentException e) {
                no = true;
            }
            ok("jalur ditolak: " + s, no);
        }

        String list = "[{`jenis`:`kotak`,`w`:160,`h`:160,`sudut`:24,`isi`:{`gradasi`:[`#201c2d`,`#443`],`arah`:135}},"
                + "{`jenis`:`grup`,`x`:10,`y`:40,`ulang`:`=barang`,`dy`:30,`anak`:[{`jenis`:`teks`,`teks`:`{i + 1}. {baris.n}`,`ukuran`:14,`lebar`:100,`ketuk`:{`ubah`:{`baris.beres`:`=!baris.beres`}}},"
                + "{`jenis`:`ikon`,`ikon`:`close`,`x`:120,`ukuran`:20,`nama`:`Hapus`,`ketuk`:{`hapus`:`barang[i]`}}]},"
                + "{`jenis`:`lingkaran`,`x`:80,`y`:`=20 + 5 * ayun(t)`,`r`:5,`isi`:`=hitung(barang, 'beres') > 0 ? '#7fdcb0' : '#ff9db0'`},"
                + "{`jenis`:`teks`,`teks`:`Tambah`,`ukuran`:12,`y`:140,`ketuk`:{`tambah`:{`daftar`:`barang`,`nilai`:{`n`:`Baru {panjang(barang)}`,`beres`:false}},`ubah`:{`kali`:`=kali + 1`}}}]";
        String data = "{`kali`:0,`barang`:[{`n`:`Beras`},{`n`:`Telur`},{`n`:`Susu`}]}";
        ok("rancangan yang benar diterima", check(list, data).isEmpty());
        if (!check(list, data).isEmpty()) System.out.println("       " + check(list, data));
        JSONObject d = design(list, data);
        ok("yang bergerak hanya lingkarannya", java.util.Arrays.equals(WidgetRancangan.moving(d), new int[] {2, 3}));
        List<WidgetRancangan.Titik> t = taps(d);
        ok("tujuh tempat ketuk, di tempat yang benar", t.size() == 7 && t.get(2).top == 70 && t.get(2).left == 10 && t.get(3).left == 130 && t.get(3).right == 150);
        tap(d, t.get(2));
        ok("centang kena baris kedua saja", d.getJSONObject("data").getJSONArray("barang").getJSONObject(1).optBoolean("beres") && !d.getJSONObject("data").getJSONArray("barang").getJSONObject(0).optBoolean("beres"));
        ok("ketukan lama pada baris yang sudah berubah diabaikan", tap(d, t.get(3)) == null);
        ok("ketukan lama pada baris yang tetap diterima", tap(d, t.get(5)) != null && d.getJSONObject("data").getJSONArray("barang").length() == 2);
        tap(d, t.get(6));
        JSONArray l = d.getJSONObject("data").getJSONArray("barang");
        ok("tambah dan ubah sekaligus", l.length() == 3 && l.getJSONObject(2).getString("n").equals("Baru 2") && d.getJSONObject("data").getInt("kali") == 1);

        String one = "`jenis`:`teks`,`ukuran`:12,`teks`:";
        refused("jenis asing", "[{`jenis`:`html`}]", "{}", "tidak ada");
        refused("isian asing", "[{" + one + "`a`,`warna`:`#fff`}]", "{}", "warna tidak dikenal");
        refused("rumus salah di cabang yang tidak tampil", "[{" + one + "`a`,`tampil`:false,`x`:`=1 +`}]", "{}", "belum selesai");
        refused("data yang tidak ada", "[{" + one + "`{uang}`}]", "{}", "uang");
        refused("angka tanpa =", "[{" + one + "`a`,`x`:`10`}]", "{}", "harus angka");
        refused("warna salah", "[{" + one + "`a`,`isi`:`merah`}]", "{}", "merah");
        refused("baris di luar ulangan", "[{" + one + "`{baris.n}`}]", "{}", "diulang");
        refused("ketuk mengubah yang bukan datanya", "[{" + one + "`a`,`ketuk`:{`ubah`:{`hp.baterai`:1}}}]", "{}", "bukan tempat");
        refused("ketuk mengubah nama yang tidak ada", "[{" + one + "`a`,`ketuk`:{`ubah`:{`x`:1}}}]", "{}", "bukan tempat");
        refused("ikon yang diketuk tanpa nama", "[{`jenis`:`ikon`,`ikon`:`add`,`ukuran`:20,`ketuk`:{`segarkan`:true}}]", "{}", "punya nama");
        refused("alat keluar folder", "[{" + one + "`a`,`ketuk`:{`jalankan`:`../sh`,`ke`:`a`}}]", "{}", "tanpa folder");
        refused("lokasi tanpa program", "[{" + one + "`a`,`ketuk`:{`segarkan`:true,`lokasi`:true}}]", "{}", "lokasi harus true");
        refused("lokasi dengan masukan bukan objek", "[{" + one + "`a`,`ketuk`:{`jalankan`:`krl`,`ke`:`a`,`masukan`:3,`lokasi`:true}}]", "{}", "harus objek");
        refused("ulangan berlebihan", "[{`jenis`:`grup`,`ulang`:60,`anak`:[{`jenis`:`grup`,`ulang`:60,`anak`:[{" + one + "`a`}]}]}]", "{}", "terlalu banyak");
        refused("nama data milik sistem", "[{" + one + "`a`}]", "{`waktu`:1}", "tidak boleh");
        refused("kosong", "[]", "{}", "kosong");
        JSONObject s = design("[{" + one + "`{langsung.cuaca.suhu}`}]", "{}").put("segar", new JSONArray().put(j("{`setiap`:5,`jalankan`:`cuaca`,`ke`:`cuaca`}")));
        ok("segar terlalu sering ditolak", WidgetRancangan.check(s, null, HP).toString().contains("60"));
        s.getJSONArray("segar").getJSONObject(0).put("setiap", 900);
        ok("data langsung yang belum ada menjadi –", WidgetRancangan.check(s, null, HP).isEmpty()
                && WidgetRancangan.frame(s, WidgetRancangan.env(s, null, HP, 0), 0, 1, 0, null).getJSONObject(0).getString("teks").equals("–"));

        int[][] kanvas = {{160, 170}, {340, 170}};
        int seen = 0;
        for (String x : java.nio.file.Files.readAllLines(java.nio.file.Paths.get("app/layar/widget.txt"))) if (x.startsWith("{")) {
            JSONObject o = new JSONObject(x);
            JSONObject g = o.optJSONObject("gerak");
            o.put("nama", "contoh").put("judul", "Contoh").put("segar", new JSONArray()).put("kanvas", new JSONArray().put(kanvas[seen][0]).put(kanvas[seen][1]));
            if (g != null) o.put("putaran", g.get("putaran")).put("bingkai", g.get("bingkai"));
            List<String> r = WidgetRancangan.check(o, null, HP);
            ok("contoh panduan ke-" + ++seen + " lolos " + r, r.isEmpty());
        }
        ok("panduan punya dua contoh", seen == 2);

        System.out.println(bad == 0 ? "SEMUA LULUS" : bad + " GAGAL");
        System.exit(bad == 0 ? 0 : 1);
    }
}
