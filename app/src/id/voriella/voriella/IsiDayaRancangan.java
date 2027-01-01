package id.voriella.voriella;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Animasi isi daya buatan Voriella. Bentuk dan rumusnya sama dengan widget, tetapi kanvasnya satu layar penuh dan diputar sekali: t berjalan
 * dari 0 (charger baru dicolok) sampai 1 (selesai). Tanpa Android, supaya bisa diuji.
 */
final class IsiDayaRancangan {
    static final double SHORT = 2, LONG = 8, USUAL = 4.5;

    private IsiDayaRancangan() { }

    /** Yang tidak diisi tetap seperti adanya. was: null bila animasinya baru. */
    static JSONObject whole(JSONObject was, JSONObject in, int w, int h) throws JSONException {
        if (was == null) for (String k : new String[] {"judul", "gambar"}) if (!in.has(k)) throw new IllegalArgumentException("Animasi itu belum ada, jadi isian " + k + " harus ada.");
        JSONObject p = was == null ? new JSONObject().put("data", new JSONObject()).put("lama", USUAL).put("kanvas", new JSONArray().put(w).put(h)) : new JSONObject(was.toString());
        for (String k : new String[] {"nama", "judul", "lama", "latar", "gambar", "data"}) if (in.has(k)) p.put(k, in.get(k));
        return p;
    }

    static JSONObject phone(int level) throws JSONException {
        return new JSONObject().put("baterai", level).put("mengisi", true).put("simpanan_sisa", 0).put("simpanan_total", 0).put("memori_sisa", 0).put("memori_total", 0);
    }

    private static JSONObject ground(JSONObject d) throws JSONException {
        JSONArray k = d.getJSONArray("kanvas");
        JSONObject box = new JSONObject().put("jenis", "kotak").put("w", k.get(0)).put("h", k.get(1)).put("isi", d.opt("latar"));
        return new JSONObject().put("data", d.getJSONObject("data")).put("gambar", new JSONArray().put(box));
    }

    /** Kesalahan yang bisa diperbaiki Voriella; kosong bila animasinya bisa diputar pada isi baterai berapa pun. */
    static List<String> check(JSONObject d) {
        Set<String> bad = new LinkedHashSet<>();
        try {
            String title = d.optString("judul").trim();
            if (title.isEmpty() || title.length() > 40) bad.add("judul harus 1 sampai 40 huruf.");
            if (!(d.optDouble("lama") >= SHORT && d.optDouble("lama") <= LONG)) bad.add("lama harus " + (int) SHORT + " sampai " + (int) LONG + " detik.");
            if (taps(d.opt("gambar"))) bad.add("ketuk tidak berlaku di animasi ini: sentuhan menutupnya.");
            if (!d.has("latar")) bad.add("latar belum ada.");
            if (!bad.isEmpty()) return new ArrayList<>(bad);
            JSONObject like = new JSONObject(d.toString()).put("ukuran", "4x4").put("segar", new JSONArray());
            like.remove("latar");
            for (int level : new int[] {0, 7, 50, 100}) {
                bad.addAll(WidgetRancangan.check(like, null, phone(level)));
                if (!bad.isEmpty()) break;
                Putar p = new Putar(d, level, 0);
                for (double t : new double[] {.1, .75, 1}) p.at(t);
            }
            if (bad.isEmpty() && WidgetRancangan.moving(d)[0] == WidgetRancangan.moving(d)[1]) bad.add("Tidak ada yang bergerak: pakai t di rumusnya.");
        } catch (JSONException | IllegalArgumentException e) {
            bad.add(String.valueOf(e.getMessage()));
        }
        return new ArrayList<>(bad);
    }

    private static boolean taps(Object v) {
        if (v instanceof JSONArray) for (int i = 0; i < ((JSONArray) v).length(); i++) if (taps(((JSONArray) v).opt(i))) return true;
        if (!(v instanceof JSONObject)) return false;
        JSONObject o = (JSONObject) v;
        return o.has("ketuk") || taps(o.opt("anak"));
    }

    /** Satu kali putar pada satu isi baterai. Yang diam dihitung sekali. */
    static final class Putar {
        final JSONArray ground, below, above;
        final double w, h;
        private final JSONObject design;
        private final Rumus.Isi env;
        private final int[] moving;

        Putar(JSONObject d, int level, long now) throws JSONException {
            design = d;
            env = WidgetRancangan.env(d, null, phone(level), now == 0 ? System.currentTimeMillis() : now);
            moving = WidgetRancangan.moving(d);
            w = d.getJSONArray("kanvas").getDouble(0);
            h = d.getJSONArray("kanvas").getDouble(1);
            ground = WidgetRancangan.frame(ground(d), env, 0, 1, 0, null);
            below = WidgetRancangan.frame(d, env, 0, moving[0], 0, null);
            above = WidgetRancangan.frame(d, env, moving[1], d.getJSONArray("gambar").length(), 0, null);
        }

        /** Yang bergerak, pada saat t. */
        JSONArray at(double t) throws JSONException {
            return WidgetRancangan.frame(design, env, moving[0], moving[1], t, null);
        }
    }

    /** Bagian panduan widget yang juga berlaku di sini, supaya keduanya tidak pernah berbeda. */
    static String shared(String widget) {
        StringBuilder b = new StringBuilder();
        for (String s : widget.split("\n(?=## )")) if (s.startsWith("## Rancangan") || s.startsWith("## Rumus") || s.startsWith("## Ikon")) b.append(s.trim()).append("\n\n");
        return b.toString();
    }
}
