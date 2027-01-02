package id.voriella.voriella;

import android.content.Context;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Alat untuk pohon evolusi: ia mengubah kode aplikasinya sendiri di ruangnya, dan hasilnya menjadi satu titik di pohon. Yang dipakai dipilih pengguna. */
final class Evolusi {
    private static final String AT = AsistenDiri.HOME + "/evolusi", SCRIPT = AT + "/evolusi.sh";
    private static final long LARGEST = 120L << 20;

    /** Titik yang baru ditanam dan belum ditawarkan kepada pengguna; 0: tidak ada. */
    static volatile int fresh;

    private static final String GUIDE = "Kodenya (Java tanpa Gradle, GPL v3) ada di " + AT + "/kode, satu cabang git untuk tiap titik. Hasilnya dijalankan di dalam aplikasi yang sama: ingatan, percakapan, ruang, login, dan izinnya satu, dipakai bersama semua titik.\n\n"
            + "Cara bekerja:\n"
            + "1. Cari dulu apakah cukup dengan layar, widget, animasi, atau skill. Bila cukup, tawarkan itu: kode hanya diubah bila memang perlu.\n"
            + "2. Baca kode di sekitarnya sebelum mengubah, dan ikuti gayanya. Ubah sesedikit mungkin, supaya mudah digabung dengan versi baru.\n"
            + "3. Kalimat di layar ditulis lewat Kata.t atau Kata.f, dan terjemahannya ditambahkan di app/bahasa/en.json; ujinya memeriksa itu. SDK-nya Android 14, dan aplikasinya harus jalan sejak Android 11.\n"
            + "4. Tidak bisa diubah: AndroidManifest.xml (izin, layar, dan layanan baru), app/res/xml, nama aplikasi dan ikonnya, serta program bawaannya. Layar baru dibuat sebagai bagian dari layar yang ada. Bila permintaannya perlu itu, katakan terus terang.\n"
            + "5. Bentuk data yang disimpan (ingatan, percakapan, setelan, layar, widget) jangan diubah sampai titik lain tidak bisa membacanya. Menambah isian baru boleh.\n"
            + "6. Catat tiap permintaan pengguna di EVOLUSI.md: apa yang diminta, letaknya, dan cara memastikannya masih bekerja. Lalu git commit. Yang belum di-commit tidak mau dirakit.\n"
            + "7. rakit, lalu alat evolusi_tanam. Jangan bilang sudah berubah: pengguna yang memilih memakainya, di pertanyaan yang muncul sesudah jawabanmu atau di Dirinya > Pohon evolusi.\n\n"
            + "Jangan melonggarkan yang menjaga pengguna: persetujuan, daftar aplikasi yang tertutup (TanganAturan), batas jadwal, penyimpanan kunci, dan batas ruangmu. "
            + "Bila permintaannya menyentuh itu, jelaskan akibatnya dan tanyakan dulu. Jangan memasukkan ingatan, kunci, atau data pengguna ke dalam kode, dan jangan mengirim kunci atau login ke mana pun.";

    private static final String MERGE = "\n\nMenggabungkan versi baru: untuk tiap bentrokan, bandingkan ketiganya: asal, punyamu, dan yang baru. Perbaikan dari versi baru diambil; yang diminta pengguna dipertahankan. "
            + "Bila keduanya mengerjakan hal yang sama, pakai yang lebih baik dan pindahkan kelebihan yang satu ke yang lain; bila itu soal selera, tanyakan pengguna. Yang tidak bentrok pun bisa berubah arti: "
            + "periksa berkas yang diubah keduanya. Sesudah itu git add dan git commit, periksa tiap isi EVOLUSI.md satu per satu, rakit, tanam, dan laporkan apa yang baru, apa yang dipertahankan, dan apa yang digabung. "
            + "Bila tidak berhasil, batalkan dengan cara yang ditulis skripnya.";

    private Evolusi() {
    }

    static void tools(Context c, AsistenDiri self, List<AsistenAgen.Alat> l) {
        if (android.os.Build.VERSION.SDK_INT < 30) return;
        Pohon tree = new Pohon(c.getFilesDir());
        l.add(new AsistenAgen.Alat("evolusi_mulai", "Pohon evolusi: mengubah kode aplikasimu sendiri. Pakai bila pengguna meminta kemampuan atau tampilan aplikasi yang tidak bisa dibuat dengan alat lain, "
                + "atau meminta menggabungkan versi baru ke hasil ubahannya. Bila pengguna belum meminta atau menyetujui perubahan pada aplikasinya, tawarkan dulu dan tunggu jawabannya. Panggil ini dulu: ia memberi nomor titik dan langkahnya.",
                "cara", "string", "baru: cabang baru dari satu titik. ubah: mengubah titik yang belum punya anak. gabung: menggabungkan versi Voriella yang terpasang ke satu titik.",
                "titik", "integer", "Nomor titik asalnya. 0: Voriella yang asli, hanya untuk cara baru. Bila pengguna tidak menyebutnya, pakai titik yang sedang dipakai.") {
            @Override
            String asks(JSONObject in) {
                return self.evolving() ? null : Kata.t("Mulai berevolusi?\n\nKode sumber aplikasi ini diunduh ke ruang kerjanya bersama alat perakitnya, sekitar 400 MB, dan memakai 1,5 GB penyimpanan. Yang asli selalu tetap ada.");
            }

            @Override
            String verb(JSONObject in) {
                return "Mulai";
            }

            @Override
            String doing(JSONObject in) {
                return Kata.t("Membuka pohon evolusi");
            }

            @Override
            String run(JSONObject in) throws Exception {
                String how = in.getString("cara"), v = Perbarui.version(c);
                int at = in.getInt("titik");
                Pohon.Titik t = tree.get(at);
                if (at != 0 && t == null) throw new IllegalArgumentException("Titik " + at + " tidak ada.\n" + told(tree));
                boolean fresh = how.equals("baru"), merge = how.equals("gabung");
                if (!fresh && !merge && !how.equals("ubah")) throw new IllegalArgumentException("Caranya baru, ubah, atau gabung.");
                if (!fresh && at == 0) throw new IllegalArgumentException("Voriella yang asli tidak bisa diubah. Pakai cara baru.");
                if (merge && t.base.equals(v)) throw new IllegalArgumentException("Titik ini sudah memakai versi " + v + ".");
                String note = "";
                if (!fresh && !tree.leaf(at)) {
                    fresh = true;
                    note = "Titik " + at + " sudah punya anak, jadi tidak diubah. Ini menjadi cabang baru darinya; beri tahu pengguna.\n";
                }
                LinuxRun r = self.run("mkdir -p " + AT + " && printf %s \"$ISI\" > " + SCRIPT + " && chmod 755 " + SCRIPT, 30, "ISI=" + AsistenDiri.asset(c, "evolusi.sh"));
                if (r.code != 0) throw new IOException(r.told());
                int id = fresh ? tree.next() : at;
                String go = SCRIPT + " siapkan " + v + " && " + SCRIPT + (fresh ? " mulai " + id + " " + at + " " + v : " lanjut " + id) + (merge ? " && " + SCRIPT + " gabung " + id + " " + v : "");
                return note + "Titikmu: " + id + ". Jalankan, dengan batas waktu 1200 detik untuk tiap langkah:\n1. " + go + "\n2. ubah kodenya, catat di EVOLUSI.md, lalu git commit\n3. " + SCRIPT + " rakit " + id
                        + "\n4. evolusi_tanam\nPersiapan pertama dan tiap perakitan perlu beberapa menit.\n\n" + GUIDE + (merge ? MERGE : "") + "\n\n" + told(tree);
            }
        });
        l.add(new AsistenAgen.Alat("evolusi_tanam", "Tanam hasil rakit di pohon evolusi, sesudah evolusi.sh rakit berhasil. Belum dipakai: pengguna yang memilihnya.",
                "titik", "integer", "Nomor titiknya, dari evolusi_mulai",
                "nama", "string", "Nama pendek yang dilihat pengguna di pohonnya, paling banyak 28 huruf, misalnya Jam di Kamar. Untuk ubah dan gabung: nama lamanya, kecuali isinya sudah lain.",
                "minta", "string", "Satu sampai tiga kalimat untuk pengguna: semua yang berbeda dari induknya.") {
            @Override
            String doing(JSONObject in) {
                return Kata.f("Menanam {0}", in.optString("nama"));
            }

            @Override
            String run(JSONObject in) throws Exception {
                int id = in.getInt("titik");
                String name = in.getString("nama").trim(), wish = in.getString("minta").trim();
                if (name.isEmpty() || name.length() > 28) throw new IllegalArgumentException("Namanya 1 sampai 28 huruf.");
                if (wish.isEmpty() || wish.length() > 600) throw new IllegalArgumentException("Isi minta 1 sampai 600 huruf.");
                File f = new File(c.getCacheDir(), "titik.zip");
                f.delete();
                try {
                    self.copy("/evolusi/" + id + ".zip", f, LARGEST);
                    String[] of = made(f);
                    if (!of[0].equals("" + id)) throw new IOException("Itu hasil rakit titik " + of[0] + ".");
                    Pohon.Titik t = tree.plant(id, Integer.parseInt(of[1]), name, wish, of[2], f);
                    fresh = t.id;
                    self.run("rm -f " + AT + "/" + id + ".zip", 20, null);
                    return "Tertanam: titik " + id + ", " + name + ". Sesudah jawabanmu selesai, pengguna ditanya apakah mau memakainya sekarang. Aplikasinya lalu dibuka ulang; percakapan ini tetap ada.";
                } finally {
                    f.delete();
                }
            }
        });
    }

    /** Nomor, induk, dan versi asal yang ditulis skripnya. */
    private static String[] made(File f) throws IOException {
        try (ZipFile z = new ZipFile(f)) {
            ZipEntry e = z.getEntry("assets/titik.txt");
            if (e != null && z.getEntry("classes.dex") != null && z.getEntry("resources.arsc") != null) try (InputStream in = z.getInputStream(e)) {
                ByteArrayOutputStream o = new ByteArrayOutputStream();
                byte[] b = new byte[256];
                for (int n; o.size() < 200 && (n = in.read(b)) > 0; ) o.write(b, 0, n);
                String s = new String(o.toByteArray(), StandardCharsets.UTF_8).trim();
                if (s.matches("[0-9]{1,6} [0-9]{1,6} [0-9]+\\.[0-9]+\\.[0-9]+")) return s.split(" ");
            }
        }
        throw new IOException("Itu bukan hasil rakit yang utuh. Rakit lagi dengan skripnya.");
    }

    private static String told(Pohon tree) {
        int now = tree.active();
        StringBuilder b = new StringBuilder("Pohonnya:\n- 0: Voriella yang asli").append(now == 0 ? " (dipakai)" : "");
        for (Pohon.Titik t : tree.all()) b.append("\n- ").append(t.id).append(": ").append(t.name).append(", dari ").append(t.parent).append(", versi ").append(t.base).append(now == t.id ? " (dipakai)" : "").append(". ").append(t.wish);
        return b.toString();
    }
}
