package id.voriella.voriella;

import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.List;

/** Rancangan animasi isi daya. */
public final class UjiIsiDaya {
    private static int bad;

    private static void ok(String what, boolean good) {
        System.out.println((good ? "ok    " : "GAGAL ") + what);
        if (!good) bad++;
    }

    private static JSONObject in(String more, String shapes) {
        return new JSONObject(("{`nama`:`a`,`judul`:`A`,`latar`:{`gradasi`:[`#101020`,`#304060`],`arah`:180}" + more + ",`gambar`:" + shapes + "}").replace('`', '"'));
    }

    private static List<String> check(String more, String shapes) {
        return IsiDayaRancangan.check(IsiDayaRancangan.whole(null, in(more, shapes), 360, 812));
    }

    private static final String GOOD = "[{`jenis`:`kotak`,`w`:10,`h`:10,`isi`:`#FFFFFF`},{`jenis`:`kotak`,`y`:`=800 * t`,`w`:20,`h`:`=hp.baterai`,`isi`:`#FFFFFF`},{`jenis`:`teks`,`teks`:`{bulat(hp.baterai)}%`,`ukuran`:60}]";

    public static void main(String[] a) throws Exception {
        ok("rancangan yang benar lolos: " + check("", GOOD), check("", GOOD).isEmpty());
        ok("yang diam ditolak", check("", "[{`jenis`:`kotak`,`w`:10,`h`:10}]").toString().contains("bergerak"));
        ok("ketuk ditolak, juga di dalam grup", check("", "[{`jenis`:`grup`,`anak`:[{`jenis`:`kotak`,`w`:`=t`,`h`:9,`nama`:`x`,`ketuk`:{`segarkan`:true}}]}]").toString().contains("ketuk"));
        ok("lama di luar batas ditolak", !check(",`lama`:20", GOOD).isEmpty() && !check(",`lama`:1", GOOD).isEmpty());
        ok("warna latar yang salah ditolak", !check(",`data`:{}", GOOD).contains("x") && !IsiDayaRancangan.check(IsiDayaRancangan.whole(null, in("", GOOD), 360, 812).put("latar", new JSONObject("{\"gradasi\":[\"merah\",\"#000000\"]}"))).isEmpty());
        ok("rumus yang hanya rusak saat baterai kosong ditolak", !check("", "[{`jenis`:`kotak`,`w`:`=hp.baterai == 0 ? 999999 : 40 * t`,`h`:10}]").isEmpty());
        ok("baru tanpa gambar ditolak", throwsIt(() -> IsiDayaRancangan.whole(null, new JSONObject().put("nama", "a").put("judul", "A"), 360, 812)));
        JSONObject d = IsiDayaRancangan.whole(null, in(",`lama`:3", GOOD), 360, 812), e = IsiDayaRancangan.whole(d, new JSONObject().put("nama", "a").put("judul", "B"), 1, 1);
        ok("mengubah judul mempertahankan yang lain", e.getString("judul").equals("B") && e.getDouble("lama") == 3 && e.getJSONArray("gambar").length() == 3 && e.getJSONArray("kanvas").getInt(0) == 360);
        IsiDayaRancangan.Putar p = new IsiDayaRancangan.Putar(d, 42, 0);
        JSONObject m = p.at(.5).getJSONObject(0);
        ok("t dan isi baterainya sampai", p.at(.5).length() == 1 && m.getDouble("y") == 400 && m.getDouble("h") == 42);
        ok("yang diam di bawah dan di atas", p.below.length() == 1 && p.above.getJSONObject(0).getString("teks").equals("42%"));
        ok("latarnya seluas kanvas", p.ground.getJSONObject(0).getDouble("h") == 812);
        String s = IsiDayaRancangan.shared(new String(Files.readAllBytes(Paths.get("app/layar/widget.txt")), "UTF-8"));
        ok("bagian panduan yang dipakai bersama", s.contains("## Rancangan") && s.contains("## Rumus") && s.contains("## Ikon") && !s.contains("## Ketuk") && !s.contains("## Gerak"));
        if (bad > 0) System.exit(1);
    }

    private static boolean throwsIt(Runnable r) {
        try {
            r.run();
            return false;
        } catch (IllegalArgumentException e) {
            return true;
        }
    }
}
