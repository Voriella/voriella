package id.voriella.voriella;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.BatteryManager;
import android.os.SystemClock;
import android.util.DisplayMetrics;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;

/** Alat untuk merancang animasi isi daya. Hasilnya digambar pada beberapa saat dan isi baterai, lalu diperlihatkan kepada Voriella. AI hanya dipakai saat merancang. */
final class AsistenIsiDaya {
    static final Queue<String> made = new ConcurrentLinkedQueue<>();
    static final String USUAL = "bawaan";
    private static final String NAME = "Nama tetapnya: huruf kecil, angka, dan tanda hubung, mis. roket-lepas-landas";

    private AsistenIsiDaya() { }

    static LayarBerkas files(Context c) {
        return new LayarBerkas(c.getFilesDir(), "animasi");
    }

    /** Null bila memakai bawaannya, atau bila yang dipilih tidak ada lagi. */
    static JSONObject chosen(Context c) {
        return read(c, IsiDayaActivity.picked(c));
    }

    static JSONObject read(Context c, String name) {
        try {
            return name == null || name.equals(USUAL) ? null : files(c).read(name);
        } catch (IOException | JSONException | IllegalArgumentException e) {
            return null;
        }
    }

    private static int level(Context c) {
        return Math.max(0, Math.min(100, c.getSystemService(BatteryManager.class).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)));
    }

    private static String keep(Context c, JSONObject d, JSONObject was, AsistenAgen.Alat tool) throws Exception {
        LayarBerkas files = files(c);
        String name = d.getString("nama");
        if (name.equals(USUAL)) throw new IllegalArgumentException("Nama “" + USUAL + "” dipakai untuk animasi aslinya. Pilih nama lain.");
        files.read(name);  // memeriksa namanya
        List<String> wrong = IsiDayaRancangan.check(d);
        if (!wrong.isEmpty()) throw new IOException("Belum disimpan. Yang harus diperbaiki:\n- " + String.join("\n- ", wrong));
        Set<String> notes = new LinkedHashSet<>();
        int now = level(c);
        tool.picture = look(c, d, now, notes);
        IsiDayaRancangan.Putar p = new IsiDayaRancangan.Putar(d, now, 0);
        for (int i = 0; i < 5; i++) p.at(i / 5.0);
        long t = SystemClock.elapsedRealtimeNanos();
        for (int i = 0; i < 10; i++) p.at(i / 10.0);
        long each = (SystemClock.elapsedRealtimeNanos() - t) / 10_000_000;
        if (each > 14) notes.add("Perhitungan tiap bingkainya " + each + " milidetik, jadi bisa tersendat. Kurangi bentuk yang bergerak atau pindahkan yang diam ke awal daftar.");
        JSONObject had = files.read(name);
        if ((had == null ? 0 : had.optLong("versi")) != (was == null ? 0 : was.optLong("versi"))) throw new IOException("Animasi itu berubah selagi diperiksa. Lihat lagi isinya dulu.");
        files.write(d);
        made.remove(name);
        made.add(name);
        StringBuilder b = new StringBuilder("Tersimpan. ").append(name.equals(IsiDayaActivity.picked(c)) ? "Animasi ini sedang dipakai, jadi langsung berganti." : "Belum dipakai: panggil isidaya_pakai bila pengguna mau.");
        if (!tool.blind) b.append("\nGambarnya terlampir, enam kotak. Baris atas: awal, sepertiga, dan dua pertiga jalannya pada baterai ").append(now).append("%. Baris bawah: hampir selesai pada ").append(now)
                .append("%, pada 7%, dan pada 100%. Nilai seperti seorang perancang, dan perbaiki yang belum pantas.");
        for (String n : notes) b.append("\nPerhatikan: ").append(n);
        return b.toString();
    }

    private static byte[] look(Context c, JSONObject d, int now, Set<String> notes) throws JSONException {
        int w = 300, h = (int) Math.round(w * d.getJSONArray("kanvas").getDouble(1) / d.getJSONArray("kanvas").getDouble(0)), gap = 12;
        Bitmap b = Bitmap.createBitmap(3 * w + 4 * gap, 2 * h + 3 * gap, Bitmap.Config.ARGB_8888);
        Canvas to = new Canvas(b);
        to.drawColor(0xFF808080);
        double[] when = {.08, .34, .64, .88, .88, .88};
        int[] level = {now, now, now, now, 7, 100};
        for (int i = 0; i < 6; i++) {
            to.save();
            to.translate(gap + i % 3 * (w + gap), gap + i / 3 * (h + gap));
            to.clipRect(0, 0, w, h);
            WidgetLukis.play(c, to, new IsiDayaRancangan.Putar(d, level[i], 0), when[i], w, h, notes);
            to.restore();
        }
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        b.compress(Bitmap.CompressFormat.JPEG, 86, o);
        b.recycle();
        return o.toByteArray();
    }

    private static String list(Context c) {
        String now = IsiDayaActivity.picked(c);
        StringBuilder b = new StringBuilder("- " + USUAL + ": " + AsistenAgen.NAME + " menangkap cahaya" + (chosen(c) == null ? " (sedang dipakai)" : ""));
        for (JSONObject d : files(c).all()) b.append("\n- ").append(d.optString("nama")).append(": ").append(d.optString("judul")).append(d.optString("nama").equals(now) ? " (sedang dipakai)" : "");
        return b.toString();
    }

    static void tools(Context c, List<AsistenAgen.Alat> l, boolean alone) {
        l.add(new AsistenAgen.Alat("isidaya_panduan", "Cara membuat animasi layar penuh yang muncul saat charger dicolok (animasi ngecas), dan daftar yang sudah ada. Baca sekali sebelum isidaya_tulis.") {
            @Override
            String doing(JSONObject in) {
                return Kata.t("Membaca cara membuat animasi isi daya");
            }

            @Override
            String run(JSONObject in) throws Exception {
                int[] k = canvas(c);
                return LayarWeb.asset(c, "isidaya.txt") + "\nKanvas di HP ini: " + k[0] + " x " + k[1] + ", satu layar penuh.\n\n" + IsiDayaRancangan.shared(LayarWeb.asset(c, "widget.txt")) + "## Animasi yang sudah ada\n" + list(c);
            }
        });
        l.add(new AsistenAgen.Alat("isidaya_tulis", "Buat atau ubah animasi layar penuh yang muncul saat charger dicolok, dengan rupa dan gerak yang kamu rancang sendiri. Hasilnya digambar dan diperlihatkan kepadamu. "
                + "Buat hanya bila pengguna memintanya atau setuju. Bila namanya sudah ada, isian yang disertakan menggantikan yang lama dan yang lain tetap.",
                "nama", "string", NAME, "?judul", "string", "Judul yang dibaca pengguna, paling banyak 40 huruf", "?lama", "number", "Lamanya dalam detik, 2 sampai 8; bawaan 4.5",
                "?latar", "object", "{\"gradasi\": [warna, …], \"arah\": 180} untuk seluruh layar", "?gambar", "array", "Bentuk-bentuknya, yang pertama paling bawah, sesuai isidaya_panduan",
                "?data", "object", "Nilai tetap yang dipakai rumusnya", LayarBerkas.AGAIN[0], LayarBerkas.AGAIN[1], LayarBerkas.AGAIN[2]) {
            @Override
            String doing(JSONObject in) {
                return in.has("judul") ? Kata.f("Merancang animasi {0}", in.optString("judul")) : Kata.t("Mengubah animasi isi daya");
            }

            @Override
            String run(JSONObject in) throws Exception {
                JSONObject was = files(c).read(in.getString("nama"));
                if (was == null) files(c).fresh(in);
                int[] k = canvas(c);
                return keep(c, IsiDayaRancangan.whole(was, in, k[0], k[1]), was, this);
            }
        });
        l.add(new AsistenAgen.Alat("isidaya_lihat", "Isi lengkap satu animasi isi daya beserta gambarnya, sebelum mengubahnya.", "nama", "string", NAME) {
            @Override
            String doing(JSONObject in) {
                return Kata.t("Melihat animasi isi daya");
            }

            @Override
            String run(JSONObject in) throws Exception {
                JSONObject d = files(c).read(in.getString("nama"));
                if (d == null) throw new IllegalArgumentException("Tidak ada animasi bernama itu. Yang ada:\n" + list(c));
                picture = look(c, d, level(c), new LinkedHashSet<>());
                return d.toString();
            }
        });
        l.add(new AsistenAgen.Alat("isidaya_hapus", "Hapus satu animasi isi daya buatanmu.", "nama", "string", NAME) {
            @Override
            String asks(JSONObject in) throws Exception {
                JSONObject d = files(c).read(in.getString("nama"));
                if (d == null) throw new IllegalArgumentException(Kata.t("Tidak ada animasi bernama itu."));
                return Kata.f("Hapus animasi “{0}”?\n\nIni tidak bisa dibatalkan.", d.optString("judul"));
            }

            @Override
            String verb(JSONObject in) {
                return "Hapus";
            }

            @Override
            String doing(JSONObject in) {
                return Kata.t("Menghapus animasi isi daya");
            }

            @Override
            String run(JSONObject in) {
                files(c).delete(in.optString("nama"));
                return "Terhapus.";
            }
        });
        if (!alone) l.add(new AsistenAgen.Alat("isidaya_pakai", "Pilih animasi yang muncul saat charger dicolok, dan putar contohnya sekarang.", "nama", "string", "Nama animasinya, atau " + USUAL + " untuk yang asli") {
            @Override
            String doing(JSONObject in) {
                return Kata.t("Memasang animasi isi daya");
            }

            @Override
            String run(JSONObject in) throws Exception {
                String n = in.getString("nama");
                if (!n.equals(USUAL) && files(c).read(n) == null) throw new IllegalArgumentException("Tidak ada animasi bernama itu. Yang ada:\n" + list(c));
                IsiDayaActivity.pick(c, n);
                boolean front = Panggilan.inside;
                if (front) IsiDayaActivity.sample(c, n);
                return "Terpasang" + (front ? ", dan contohnya sedang diputar di layar." : ".")
                        + (!Panggilan.chosen(c) ? " Tetapi " + AsistenAgen.NAME + " belum menjadi asisten bawaan HP, jadi animasinya belum akan muncul. Caranya: Dirinya, lalu Animasi isi daya." : !IsiDayaActivity.on(c) ? " Tetapi Animasi isi daya sedang dimatikan pengguna di halaman Dirinya." : "")
                        + (IsiDayaActivity.locked(c) ? "" : " Muncul bila charger dicolok selagi HP tidak terkunci.");
            }
        });
    }

    /** Lebar 360, tinggi mengikuti layar HP ini dalam posisi berdiri. */
    static int[] canvas(Context c) {
        DisplayMetrics m = new DisplayMetrics();
        c.getSystemService(android.hardware.display.DisplayManager.class).getDisplay(android.view.Display.DEFAULT_DISPLAY).getRealMetrics(m);
        int a = Math.min(m.widthPixels, m.heightPixels), b = Math.max(m.widthPixels, m.heightPixels);
        return new int[] {360, Math.max(480, Math.min(1000, Math.round(360f * b / a)))};
    }
}
