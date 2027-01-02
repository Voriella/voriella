package id.voriella.voriella;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

/** Alat untuk membuat widget layar utama. Tiap rancangan digambar dulu, dan gambarnya kembali ke Voriella supaya ia menilai hasilnya sendiri. */
final class AsistenWidget {
    /** Yang baru dibuat atau diubah: percakapan menawarkan melihatnya. */
    static final Queue<String> made = new ConcurrentLinkedQueue<>();
    private static final String NAME = "Nama tetapnya: huruf kecil, angka, dan tanda hubung, mis. hitung-mundur";

    private AsistenWidget() { }

    /** Yang tidak diisi tetap seperti adanya. was: null bila widgetnya baru. */
    private static JSONObject whole(Context c, JSONObject was, JSONObject in) throws JSONException {
        if (was == null) for (String k : new String[] {"judul", "ukuran", "gambar"}) if (!in.has(k)) throw new IllegalArgumentException("Widget itu belum ada, jadi isian " + k + " harus ada.");
        JSONObject p = was == null ? new JSONObject().put("data", new JSONObject()).put("segar", new JSONArray()) : new JSONObject(was.toString());
        for (String k : new String[] {"nama", "judul", "ukuran", "gambar", "data", "segar"}) if (in.has(k)) p.put(k, in.get(k));
        JSONObject g = in.optJSONObject("gerak");
        if (g != null) for (String k : new String[] {"putaran", "bingkai"}) if (g.has(k)) p.put(k, g.get(k));
        int[] u = Widget.usual(c, p.optString("ukuran"));
        JSONArray had = p.optJSONArray("kanvas");
        boolean same = had != null && (!in.has("ukuran") || in.getString("ukuran").equals(was.optString("ukuran")));
        return p.put("kanvas", new JSONArray().put(in.has("lebar") ? in.getInt("lebar") : same ? had.get(0) : u[0]).put(in.has("tinggi") ? in.getInt("tinggi") : same ? had.get(1) : u[1]));
    }

    private static WidgetLukis.Hasil look(Context c, JSONObject d, AsistenAgen.Alat tool) throws JSONException {
        JSONArray k = d.getJSONArray("kanvas");
        float s = (float) Math.min(3, 760 / Math.max(k.getDouble(0), k.getDouble(1)));
        int w = Math.round((float) k.getDouble(0) * s), h = Math.round((float) k.getDouble(1) * s);
        WidgetLukis.Hasil r = WidgetLukis.paint(c, d, Widget.live(c, d.getString("nama")), w, h, null);
        tool.picture = WidgetLukis.look(r, w, h);
        return r;
    }

    private static String keep(Context c, JSONObject d, JSONObject was, AsistenAgen.Alat tool) throws Exception {
        String name = d.getString("nama"), title = d.optString("judul").trim();
        LayarBerkas files = Widget.files(c);
        files.read(name);  // memeriksa namanya
        if (title.isEmpty() || title.length() > 40) throw new IllegalArgumentException("Judul harus 1 sampai 40 huruf.");
        StringBuilder more = new StringBuilder();
        JSONArray s = d.getJSONArray("segar");
        List<String> wrong = WidgetRancangan.check(d, Widget.live(c, name), LayarWeb.phone(c));
        if (wrong.isEmpty()) {
            // Programnya dijalankan sekarang juga, supaya yang dilihat dan diperiksa adalah isi yang sebenarnya.
            for (int i = 0; i < s.length(); i++) {
                String bad = Widget.run(c, name, s.getJSONObject(i));
                more.append("\nHasil ").append(s.getJSONObject(i).getString("jalankan")).append(": ").append(bad != null ? "GAGAL. " + bad : shorten(String.valueOf(Widget.live(c, name).optJSONObject("langsung").opt(s.getJSONObject(i).getString("ke")))));
            }
            if (s.length() > 0) wrong = WidgetRancangan.check(d, Widget.live(c, name), LayarWeb.phone(c));
        }
        if (!wrong.isEmpty()) throw new IOException("Belum disimpan. Yang harus diperbaiki:\n- " + String.join("\n- ", wrong) + more);
        WidgetLukis.Hasil r = look(c, d, tool);
        for (String n : r.notes) more.append("\nPerhatikan: ").append(n);
        JSONObject now = files.read(name);
        if ((now == null ? 0 : now.optLong("versi")) != (was == null ? 0 : was.optLong("versi"))) throw new IOException("Widget itu berubah selagi diperiksa. Lihat lagi isinya dulu.");
        files.write(d);
        Widget.watch(c);
        Widget.all(c, name);
        made.remove(name);
        made.add(name);
        int id = Widget.placed(c, name);
        return "Tersimpan. " + (id != 0 ? "Yang terpasang di layar utama sudah berganti. " + fits(c, d, id) : "Belum terpasang di layar utama: pakai widget_pasang bila pengguna mau.")
                + (r.frames.isEmpty() ? "\nWidget ini diam. Kecuali pengguna meminta yang diam, beri satu gerak kecil yang cocok dengan gagasannya." : "\nBergerak: " + r.frames.size() + " bingkai, " + r.each + " milidetik tiap bingkai.")
                + (tool.blind ? "" : "\nGambarnya terlampir" + (r.frames.isEmpty() ? "" : ", empat saat dalam satu putaran") + ". Nilai seperti seorang perancang: terbaca sekilas, seimbang, tidak ada yang bertabrakan atau terpotong. Bila belum bagus, perbaiki dengan widget_tulis sebelum bilang selesai.")
                + "\nTulisan di widgetnya: " + shorten(r.words) + more;
    }

    private static String shorten(String s) {
        return s.length() > 1200 ? s.substring(0, 1200) + "… (dipotong)" : s;
    }

    private static String fits(Context c, JSONObject d, int id) throws JSONException {
        int[] n = Widget.size(c, id);
        JSONArray k = d.getJSONArray("kanvas");
        double a = n[0] / (double) n[1], b = k.getDouble(0) / k.getDouble(1);
        return "Ukurannya di layar utama " + n[0] + " x " + n[1] + "." + (Math.abs(a / b - 1) < .06 ? "" : " Kanvasmu " + k.get(0) + " x " + k.get(1) + ", jadi ada tepi yang kosong. Tata ulang dengan lebar " + n[0] + " dan tinggi " + n[1] + ".");
    }

    private static String list(Context c) {
        StringBuilder b = new StringBuilder();
        for (JSONObject d : Widget.files(c).all()) b.append("- ").append(d.optString("nama")).append(": ").append(d.optString("judul")).append(" (").append(d.optString("ukuran")).append(Widget.placed(c, d.optString("nama")) == 0 ? ", belum terpasang)\n" : ", terpasang)\n");
        return b.length() == 0 ? "Belum ada widget." : b.toString().trim();
    }

    static void tools(Context c, List<AsistenAgen.Alat> l) {
        l.add(new AsistenAgen.Alat("widget_panduan", "Cara membuat widget layar utama HP: bentuk, rumus, gerak, ketukan, dan contohnya. Baca sekali sebelum widget_tulis.") {
            @Override
            String doing(JSONObject in) {
                return Kata.t("Membaca cara membuat widget");
            }

            @Override
            String run(JSONObject in) throws Exception {
                StringBuilder b = new StringBuilder(LayarWeb.asset(c, "widget.txt")).append("\n## Ukuran di HP ini\n");
                for (String s : WidgetRancangan.SIZES) {
                    int[] u = Widget.usual(c, s);
                    b.append("- ").append(s).append(": kanvas bawaan ").append(u[0]).append(" x ").append(u[1]).append('\n');
                }
                return b.append("\n## Widget yang sudah ada\n").append(list(c)).append("\nBila yang diminta pengguna sudah ada di sini, pasang atau ubah yang itu; jangan membuat kembarannya.").toString();
            }
        });
        l.add(new AsistenAgen.Alat("widget_tulis", "Buat atau ubah widget untuk layar utama HP, dengan rupa, gerak, dan isi yang kamu rancang sendiri. Hasilnya digambar dan diperlihatkan kepadamu. "
                + "Buat hanya bila pengguna memintanya atau setuju. Bila namanya sudah ada, isian yang disertakan menggantikan yang lama dan yang lain tetap.",
                "nama", "string", NAME, "?judul", "string", "Judul yang dibaca pengguna, paling banyak 40 huruf", "?ukuran", "string", "Petak layar utama: 2x2, 4x1, 4x2, atau 4x4",
                "?lebar", "integer", "Lebar kanvas; kosongkan untuk ukuran sebenarnya di HP ini", "?tinggi", "integer", "Tinggi kanvas",
                "?gambar", "array", "Bentuk-bentuknya, yang pertama paling bawah, sesuai widget_panduan", "?data", "object", "Isi awal datanya", "?segar", "array", "Program yang mengisi langsung.<nama>",
                "?gerak", "object", "{\"putaran\": detik satu putaran, \"bingkai\": gambar tiap detik}", LayarBerkas.AGAIN[0], LayarBerkas.AGAIN[1], LayarBerkas.AGAIN[2]) {
            @Override
            String doing(JSONObject in) {
                return (in.has("judul") ? Kata.f("Merancang widget {0}", in.optString("judul")) : Kata.t("Mengubah widget"));
            }

            /** Hanya bila ada program yang baru kali ini diberi lokasi. */
            @Override
            String asks(JSONObject in) throws Exception {
                java.util.Set<String> now = WidgetRancangan.placed(in.opt("gambar"));
                if (now.isEmpty()) return null;
                JSONObject was = Widget.files(c).read(in.getString("nama"));
                if (was != null) now.removeAll(WidgetRancangan.placed(was.opt("gambar")));
                return now.isEmpty() ? null : Kata.f("Izinkan tombol di widget ini membaca lokasi HP?\n\nSetiap kali kamu mengetuknya, lokasi HP diberikan ke program {0} di ruang kerjaku. Program itu bisa memakai internet. Layanan AI tidak menerimanya.", String.join(", ", now));
            }

            @Override
            String verb(JSONObject in) {
                return "Izinkan";
            }

            @Override
            String run(JSONObject in) throws Exception {
                if (!WidgetRancangan.placed(in.opt("gambar")).isEmpty() && !AsistenLokasi.allowed(c))
                    throw new IOException("Izin lokasi Android belum ada. Pakai alat lokasi sekali dulu supaya Android menanyakannya kepada pengguna, lalu ulangi.");
                JSONObject was = Widget.files(c).read(in.getString("nama"));
                if (was == null) Widget.files(c).fresh(in);
                return keep(c, whole(c, was, in), was, this);
            }
        });
        l.add(new AsistenAgen.Alat("widget_lihat", "Daftar widget yang ada, atau isi lengkap satu widget beserta gambarnya sekarang.", "?nama", "string", "Kosongkan untuk daftarnya") {
            @Override
            String doing(JSONObject in) {
                return Kata.t("Melihat widget");
            }

            @Override
            String run(JSONObject in) throws Exception {
                if (!in.optString("nama").isEmpty()) {
                    JSONObject d = Widget.files(c).read(in.getString("nama"));
                    if (d == null) throw new IllegalArgumentException("Tidak ada widget bernama itu.");
                    look(c, d, this);
                    int id = Widget.placed(c, d.getString("nama"));
                    return d + "\n" + (id == 0 ? "Belum terpasang di layar utama." : "Terpasang. " + fits(c, d, id)) + "\nHasil programnya: " + shorten(Widget.live(c, d.getString("nama")).toString());
                }
                return list(c);
            }
        });
        l.add(new AsistenAgen.Alat("widget_hapus", "Hapus satu widget beserta isinya.", "nama", "string", NAME) {
            @Override
            String asks(JSONObject in) throws Exception {
                JSONObject d = Widget.files(c).read(in.getString("nama"));
                if (d == null) throw new IllegalArgumentException(Kata.t("Tidak ada widget bernama itu."));
                return Kata.f("Hapus widget “{0}”?\n\nIsinya ikut terhapus, dan ini tidak bisa dibatalkan.", d.optString("judul"));
            }

            @Override
            String verb(JSONObject in) {
                return "Hapus";
            }

            @Override
            String doing(JSONObject in) {
                return Kata.t("Menghapus widget");
            }

            @Override
            String run(JSONObject in) {
                Widget.forget(c, in.optString("nama"));
                return "Terhapus.";
            }
        });
    }

    /** Hanya di percakapan: Android menampilkan pertanyaannya sendiri, dan hanya bila aplikasi ini di depan. */
    static AsistenAgen.Alat place(Context c, BooleanSupplier seen) {
        return new AsistenAgen.Alat("widget_pasang", "Pasang widget yang sudah dibuat ke layar utama. Bila pengguna minta memasang widget, lihat dulu yang sudah ada dengan widget_lihat; buat baru hanya bila belum ada. Android menanyakannya langsung kepada pengguna. Hasilnya memuat ukuran sebenarnya di layar utama.", "nama", "string", NAME) {
            @Override
            String doing(JSONObject in) {
                return Kata.t("Memasang widget di layar utama");
            }

            @Override
            String run(JSONObject in) throws Exception {
                JSONObject d = Widget.files(c).read(in.getString("nama"));
                if (d == null) throw new IllegalArgumentException("Tidak ada widget bernama itu. Yang ada:\n" + list(c));
                String name = d.getString("nama");
                int id = Widget.placed(c, name);
                if (id != 0) return "Sudah terpasang. " + fits(c, d, id);
                FutureTask<Boolean> f = new FutureTask<>(() -> {
                    if (!seen.getAsBoolean()) throw new IOException("Layar " + AsistenAgen.NAME + " tidak di depan, jadi Android tidak mengizinkannya.");
                    return Widget.pin(c, d);
                });
                new Handler(Looper.getMainLooper()).post(f);
                boolean asked;
                try {
                    asked = f.get(20, TimeUnit.SECONDS);
                } catch (java.util.concurrent.ExecutionException e) {
                    throw e.getCause() instanceof Exception ? (Exception) e.getCause() : e;
                }
                if (!asked) return "Launcher di HP ini tidak bisa memasangnya dari aplikasi. Minta pengguna menahan bagian kosong di layar utama, memilih Widget, mencari " + AsistenAgen.NAME + " ukuran " + d.optString("ukuran")
                        + ", lalu mengetuk widgetnya dan memilih “" + d.optString("judul") + "”.";
                // Android tidak mengabari pembatalan: kotaknya sudah tampil, lalu layar ini di depan lagi tanpa widget terpasang.
                boolean shown = false;
                long back = 0;
                for (long end = SystemClock.uptimeMillis() + 60_000; SystemClock.uptimeMillis() < end; Thread.sleep(400)) {
                    id = Widget.placed(c, name);
                    if (id != 0) {
                        Thread.sleep(1500);  // ukurannya menyusul
                        return "Terpasang. " + fits(c, d, id);
                    }
                    shown |= !Panggilan.inside;
                    if (!shown || !Panggilan.inside) back = 0;
                    else if (back == 0) back = SystemClock.uptimeMillis();
                    else if (SystemClock.uptimeMillis() - back > 4000) break;
                }
                return "Belum terpasang: pengguna belum menyetujuinya, atau membatalkannya.";
            }
        };
    }
}
