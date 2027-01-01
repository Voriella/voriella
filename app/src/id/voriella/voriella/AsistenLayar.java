package id.voriella.voriella;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

/** Alat untuk membuat layar. Tiap layar digambar sekali sebelum disimpan, dan galatnya kembali ke Voriella untuk diperbaikinya. */
final class AsistenLayar {
    /** Yang baru dibuat atau diubah: percakapan menawarkan membukanya. */
    static final Queue<String> made = new ConcurrentLinkedQueue<>();
    private static final String NAME = "Nama tetapnya: huruf kecil, angka, dan tanda hubung, mis. daftar-belanja";

    private AsistenLayar() { }

    private static String keep(Context c, LayarBerkas files, JSONObject page, AsistenAgen.Alat tool) throws Exception {
        String title = page.optString("judul").trim();
        if (title.isEmpty() || title.length() > 40) throw new IllegalArgumentException("Judul harus 1 sampai 40 huruf.");
        long was = page.optLong("versi");
        String color = page.optString("warna");
        if (!color.isEmpty() && LayarWeb.color(page) == 0) throw new IllegalArgumentException("warna harus berbentuk #RRGGBB.");
        byte[][] seen = new byte[1][];
        JSONObject r = LayarWeb.check(c, page, seen);
        JSONArray wrong = r.getJSONArray("galat");
        if (wrong.length() > 0) {
            StringBuilder b = new StringBuilder("Belum disimpan. Yang harus diperbaiki:");
            for (int i = 0; i < wrong.length(); i++) b.append("\n- ").append(wrong.getString(i));
            tool.picture = seen[0];
            throw new IOException(b.toString());
        }
        JSONObject now = files.read(page.getString("nama"));
        if (now != null && now.optLong("versi") != was) throw new IOException("Layar itu berubah selagi diperiksa. Lihat lagi isinya dulu.");
        files.write(page);
        made.remove(page.getString("nama"));
        made.add(page.getString("nama"));
        StringBuilder more = new StringBuilder();
        JSONArray n = r.optJSONArray("catatan");
        for (int i = 0; n != null && i < n.length(); i++) more.append("\nPerhatikan: ").append(n.getString(i));
        tool.picture = seen[0];
        if (seen[0] != null && !tool.blind) more.append("\nGambarnya terlampir").append(page.has("halaman") ? r.optInt("tinggi") > r.optInt("layar") * 1.15 ? ": bagian atas dan bagian bawahnya" : ": dua saat yang berbeda" : "")
                .append(". Nilai seperti seorang perancang: gagasannya terasa, warnanya hidup, terbaca sekilas, tidak ada yang bertabrakan atau terpotong. Bila belum bagus, perbaiki sekali sebelum menyerahkannya.");
        return "Tersimpan. Pengguna membukanya dari menu di kiri atas. Tulisan yang terlihat di layarnya: " + r.optString("teks") + more;
    }

    private static String list(LayarBerkas files) {
        StringBuilder b = new StringBuilder();
        for (JSONObject p : files.all()) b.append("- ").append(p.optString("nama")).append(": ").append(p.optString("judul")).append('\n');
        return b.length() == 0 ? "Belum ada layar." : b.toString().trim();
    }

    static void tools(Context c, List<AsistenAgen.Alat> l) {
        LayarBerkas files = new LayarBerkas(c.getFilesDir());
        l.add(new AsistenAgen.Alat("layar_panduan", "Cara membuat layar: rancangan, yang tersedia di skripnya, dan contohnya. Baca sekali sebelum layar_tulis atau layar_ubah.",
                "?bentuk", "string", "Kosongkan. Isi komponen hanya untuk mengubah layar lama yang berbentuk komponen") {
            @Override
            String doing(JSONObject in) {
                return Kata.t("Membaca cara membuat layar");
            }

            @Override
            String run(JSONObject in) throws Exception {
                return LayarWeb.asset(c, in.optString("bentuk").equals("komponen") ? "panduan.txt" : "halaman.txt") + "\n\n## Layar yang sudah ada\n" + list(files)
                        + "\nBila yang diminta pengguna sudah ada di sini, tunjukkan atau ubah yang itu; jangan membuat kembarannya.";
            }
        });
        l.add(new AsistenAgen.Alat("layar_tulis", "Buat halaman tetap di aplikasimu untuk pengguna, misalnya pencatat, permainan, atau pemantau, dengan rupa dan gerak yang kamu rancang sendiri. Hasilnya digambar dan diperlihatkan kepadamu. "
                + "Buat hanya bila pengguna memintanya atau setuju. Bila namanya sudah ada, isian yang disertakan menggantikan yang lama, termasuk data yang sudah diisi pengguna; yang tidak disertakan tetap.",
                "nama", "string", NAME, "judul", "string", "Judul yang dibaca pengguna, paling banyak 40 huruf",
                "?halaman", "string", "Isi body: HTML dengan <style> dan <script> di dalamnya, sesuai layar_panduan", "?warna", "string", "Warna tepi atas halamannya, #RRGGBB", "?data", "object", "Isi awal datanya",
                "?komponen", "array", "Hanya untuk layar lama berbentuk komponen", "?segar", "array", "Hanya untuk layar lama berbentuk komponen", LayarBerkas.AGAIN[0], LayarBerkas.AGAIN[1], LayarBerkas.AGAIN[2]) {
            @Override
            String doing(JSONObject in) {
                return Kata.f("Membuat layar {0}", in.optString("judul"));
            }

            @Override
            String run(JSONObject in) throws Exception {
                JSONObject was = files.read(in.getString("nama"));
                if (was == null) files.fresh(in);
                return keep(c, files, LayarBerkas.whole(was, in), this);
            }
        });
        l.add(new AsistenAgen.Alat("layar_ubah", "Ubah sebagian layar yang sudah ada tanpa menyentuh isian pengguna yang lain.",
                "nama", "string", NAME, "?ganti", "array", "[{\"cari\": potongan halaman yang persis dan hanya ada satu, \"jadi\": penggantinya}]", "?warna", "string", "Warna tepi atas yang baru",
                "?komponen", "array", "Layar berbentuk komponen: yang berubah atau baru", "?buang", "string", "Layar berbentuk komponen: id yang dihapus, dipisah koma",
                "?data", "object", "Isian teratas data yang diganti") {
            @Override
            String doing(JSONObject in) {
                return Kata.t("Mengubah layar");
            }

            @Override
            String run(JSONObject in) throws Exception {
                JSONObject was = files.read(in.getString("nama"));
                if (was == null) throw new IllegalArgumentException("Tidak ada layar bernama itu.");
                return keep(c, files, LayarBerkas.part(was, in), this);
            }
        });
        l.add(new AsistenAgen.Alat("layar_lihat", "Daftar layar yang ada, atau isi lengkap satu layar beserta data yang diisi pengguna.", "?nama", "string", "Kosongkan untuk daftarnya") {
            @Override
            String doing(JSONObject in) {
                return Kata.t("Melihat layar");
            }

            @Override
            String run(JSONObject in) throws Exception {
                if (!in.optString("nama").isEmpty()) {
                    JSONObject p = files.read(in.getString("nama"));
                    if (p == null) throw new IllegalArgumentException("Tidak ada layar bernama itu.");
                    return p.toString();
                }
                return list(files);
            }
        });
        l.add(new AsistenAgen.Alat("layar_hapus", "Hapus satu layar beserta isinya.", "nama", "string", NAME) {
            @Override
            String asks(JSONObject in) throws Exception {
                JSONObject p = files.read(in.getString("nama"));
                if (p == null) throw new IllegalArgumentException(Kata.t("Tidak ada layar bernama itu."));
                return Kata.f("Hapus layar “{0}”?\n\nIsinya ikut terhapus, dan ini tidak bisa dibatalkan.", p.optString("judul"));
            }

            @Override
            String verb(JSONObject in) {
                return "Hapus";
            }

            @Override
            String doing(JSONObject in) {
                return Kata.t("Menghapus layar");
            }

            @Override
            String run(JSONObject in) {
                return files.delete(in.optString("nama")) ? "Terhapus." : "Layar itu sudah tidak ada.";
            }
        });
    }
}
