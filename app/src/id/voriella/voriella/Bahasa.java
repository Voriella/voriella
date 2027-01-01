package id.voriella.voriella;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.Resources;
import android.util.Log;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Bahasa yang ada, dan yang dipilih. Indonesia tertulis di kodenya, Inggris di APK (app/bahasa/en.json), dan yang lain ditulis Voriella di
 * ruangnya, /voriella/bahasa/kode.json; yang dipakai adalah salinannya di sini, sesudah diperiksa.
 */
final class Bahasa {
    /** Mengikuti HP. */
    static final String PHONE = "";
    static final String CODE = "[a-z]{2,3}(-[A-Za-z0-9]{2,8})?";
    private static final int LARGEST = 1 << 20;
    private static final Pattern HOLE = Pattern.compile("\\{\\d\\}");
    private static boolean begun;

    private Bahasa() { }

    private static File dir(Context c) {
        return new File(c.getFilesDir(), "bahasa");
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("voriella", 0);
    }

    /** Dipanggil di awal tiap pintu masuk aplikasi; murah sesudah yang pertama. */
    static synchronized void begin(Context c) {
        if (!begun) apply(c);
        begun = true;
    }

    static String chosen(Context c) {
        return prefs(c).getString("bahasa", PHONE);
    }

    static synchronized void choose(Context c, String code) {
        prefs(c).edit().putString("bahasa", code).apply();
        apply(c);
    }

    private static String phoneWas = "";

    /** Bahasa HP mungkin berganti selagi aplikasinya hidup. */
    static synchronized void fresh(Context c) {
        if (chosen(c).equals(PHONE) && !phoneWas.equals(Resources.getSystem().getConfiguration().getLocales().toLanguageTags())) apply(c);
    }

    private static void apply(Context c) {
        phoneWas = Resources.getSystem().getConfiguration().getLocales().toLanguageTags();
        String want = chosen(c);
        if (want.equals(PHONE)) want = phone(all(c).keySet());
        if (want.equals(Kata.HOME)) {
            Kata.use(Kata.HOME, new Locale("id", "ID"), Collections.emptyMap(), Collections.emptyMap());
            return;
        }
        try {
            JSONObject en = english(c), o = want.equals("en") ? en : new JSONObject(new String(Files.readAllBytes(new File(dir(c), want + ".json").toPath()), StandardCharsets.UTF_8));
            Map<String, String> spare = words(en);
            Kata.use(want, Locale.forLanguageTag(o.optString("suara", want)), want.equals("en") ? spare : words(o), spare);
        } catch (IOException | JSONException e) {
            Log.w("Voriella", "voriella: bahasa " + want, e);
            prefs(c).edit().remove("bahasa").apply();
            if (!want.equals("en")) apply(c);
        }
    }

    /** Bahasa HP yang pertama dikenal; Inggris bila tidak ada. */
    private static String phone(java.util.Set<String> have) {
        android.os.LocaleList l = Resources.getSystem().getConfiguration().getLocales();
        for (int i = 0; i < l.size(); i++) {
            String s = l.get(i).getLanguage();
            if (s.equals("in")) s = "id";
            for (String k : have) if (k.equals(l.get(i).toLanguageTag()) || k.equals(s)) return k;
        }
        return "en";
    }

    /** Kode dan namanya dalam bahasanya sendiri. */
    static Map<String, String> all(Context c) {
        Map<String, String> m = new java.util.LinkedHashMap<>();
        m.put("id", "Bahasa Indonesia");
        m.put("en", "English");
        File[] f = dir(c).listFiles((d, n) -> n.matches(CODE + "\\.json"));
        if (f != null) for (File x : f) try {
            m.put(x.getName().substring(0, x.getName().length() - 5), new JSONObject(new String(Files.readAllBytes(x.toPath()), StandardCharsets.UTF_8)).getString("nama"));
        } catch (IOException | JSONException e) {
            Log.w("Voriella", "voriella: bahasa", e);
        }
        return m;
    }

    private static JSONObject english(Context c) throws IOException, JSONException {
        return new JSONObject(asset(c, "en.json"));
    }

    static String asset(Context c, String name) throws IOException {
        try (InputStream in = c.getAssets().open("bahasa/" + name)) {
            ByteArrayOutputStream all = new ByteArrayOutputStream();
            byte[] b = new byte[16384];
            for (int n; (n = in.read(b)) > 0; ) all.write(b, 0, n);
            return all.toString("UTF-8");
        }
    }

    private static Map<String, String> words(JSONObject o) throws JSONException {
        Map<String, String> m = new HashMap<>();
        JSONObject k = o.getJSONObject("kata");
        for (Iterator<String> i = k.keys(); i.hasNext(); ) {
            String s = i.next();
            if (k.opt(s) instanceof String) m.put(s, k.getString(s));
        }
        return m;
    }

    private static List<String> holes(String s) {
        List<String> l = new ArrayList<>();
        for (Matcher m = HOLE.matcher(s); m.find(); ) l.add(m.group());
        Collections.sort(l);
        return l;
    }

    // ---- Suara ----

    /** Model pendengaran untuk bahasa sekarang: {berkas, sha256, ukuran, kode}. Null: yang ikut APK (Indonesia dan Melayu). */
    static String[] ear(Context c) throws IOException {
        String code = Kata.locale().getLanguage();
        if (code.equals("in")) code = "id";
        if (code.equals("id") || code.equals("ms")) return null;
        try {
            org.json.JSONArray a = new JSONObject(asset(c, "dengar.json")).getJSONObject("model").optJSONArray(code);
            return a == null ? null : new String[] {a.getString(0), a.getString(1), a.getString(2), code};
        } catch (JSONException e) {
            throw new IOException(e);
        }
    }

    /** Bahasa sekarang bisa didengar di HP ini. */
    static boolean heard(Context c) throws IOException {
        String code = Kata.locale().getLanguage();
        return ear(c) != null || code.equals("in") || code.equals("id") || code.equals("ms");
    }

    // ---- Alatnya ----

    static void tools(Context c, AsistenDiri self, List<AsistenAgen.Alat> l) {
        l.add(new AsistenAgen.Alat("bahasa_panduan", "Cara menambah bahasa pada tampilan aplikasimu, bila pengguna memintanya. Menaruh contoh lengkapnya di /voriella/bahasa/contoh-en.json.") {
            @Override
            String doing(JSONObject in) {
                return Kata.t("Membaca cara menambah bahasa");
            }

            @Override
            String run(JSONObject in) throws Exception {
                JSONObject en = english(c), k = en.getJSONObject("kata");
                List<String> keys = new ArrayList<>(new TreeSet<>(words(en).keySet()));
                StringBuilder b = new StringBuilder("{\n\"nama\": \"English\",\n\"suara\": \"en-US\",\n\"kata\": {\n");
                for (int i = 0; i < keys.size(); i++) b.append(JSONObject.quote(keys.get(i))).append(": ").append(JSONObject.quote(k.getString(keys.get(i)))).append(i + 1 < keys.size() ? ",\n" : "\n}}\n");
                String all = b.toString();
                // Satu isian lingkungan dibatasi 128 KB: dikirim sepotong-sepotong.
                self.run("mkdir -p /voriella/bahasa && : > /voriella/bahasa/contoh-en.json", 20, null);
                for (int i = 0; i < all.length(); i += 30000) self.run("printf %s \"$ISI\" >> /voriella/bahasa/contoh-en.json", 20, "ISI=" + all.substring(i, Math.min(all.length(), i + 30000)));
                return "Tampilanmu memakai bahasa Indonesia sebagai kunci. Satu bahasa = satu berkas /voriella/bahasa/<kode>.json dengan bentuk yang sama dengan /voriella/bahasa/contoh-en.json (" + keys.size() + " kalimat, satu tiap baris):\n"
                        + "{\"nama\": nama bahasanya dalam bahasa itu sendiri, \"suara\": kode BCP 47 untuk mendengar dan bicara (mis. \"ja-JP\"), \"kata\": {kalimat Indonesia: terjemahannya}}\n"
                        + "- <kode>: kode ISO, mis. ja, ar, jv, pt-BR.\n"
                        + "- {0}, {1} adalah isian: semuanya harus ada, urutannya boleh berubah. Tanda **, baris baru, dan spasi di ujung dipertahankan.\n"
                        + "- Terjemahkan maksudnya, bukan kata demi kata; hangat, singkat, dan sepanjang aslinya supaya muat di tombol. Voriella, Docker, container, dan image tidak diterjemahkan.\n"
                        + "- Tulis bertahap: baca contohnya 80 baris sekali, tulis terjemahannya sebagai bagian terpisah (JSON per bagian), lalu gabungkan dengan Python. Jangan mengarang kunci baru.\n"
                        + "- Yang belum diterjemahkan tampil dalam bahasa Inggris, jadi boleh dipasang sebagian lalu dilengkapi.\n"
                        + "Sesudah itu panggil bahasa_pasang. Bahasa yang bisa didengar di HP: " + String.join(" ", new TreeMap<>(ears(c)).keySet()) + ". Bahasa lain hanya bisa diketik.";
            }
        });
        l.add(new AsistenAgen.Alat("bahasa_pasang", "Periksa /voriella/bahasa/<kode>.json buatanmu lalu pakai sebagai bahasa tampilan aplikasi. Boleh diulang sesudah diperbaiki. Kode id dan en sudah ada, dan bisa dipilih langsung.",
                "kode", "string", "Kode bahasanya, mis. ja") {
            @Override
            String asks(JSONObject in) {
                return Kata.f("Ganti bahasa aplikasi ke {0}?", new Locale(in.optString("kode").split("-")[0]).getDisplayLanguage(Kata.locale())) + "\n\n" + Kata.t("Bisa dikembalikan kapan saja di pengaturan.");
            }

            @Override
            String verb(JSONObject in) {
                return "Ganti";
            }

            @Override
            String doing(JSONObject in) {
                return Kata.t("Memasang bahasa");
            }

            @Override
            String run(JSONObject in) throws Exception {
                String code = in.getString("kode");
                if (!code.matches(CODE)) throw new IllegalArgumentException("Kode bahasanya salah.");
                StringBuilder more = new StringBuilder();
                if (!code.equals("id") && !code.equals("en")) {
                    String s = self.read("/bahasa/" + code + ".json", LARGEST);
                    if (s == null) throw new IOException("Tidak ada berkas biasa /voriella/bahasa/" + code + ".json, atau lebih besar dari 1 MB.");
                    JSONObject o = new JSONObject(s);
                    if (o.optString("nama").trim().isEmpty() || o.optString("nama").length() > 40) throw new IllegalArgumentException("Isian nama harus 1 sampai 40 huruf.");
                    if (Locale.forLanguageTag(o.optString("suara", code)).getLanguage().isEmpty()) throw new IllegalArgumentException("Isian suara bukan kode BCP 47.");
                    Map<String, String> en = words(english(c)), got = words(o), kept = new TreeMap<>();
                    List<String> bad = new ArrayList<>(), missing = new ArrayList<>();
                    for (String k : en.keySet()) {
                        String w = got.get(k);
                        if (w == null || w.trim().isEmpty()) missing.add(k);
                        else if (!holes(w).equals(holes(k))) bad.add(k);
                        else if (w.length() > 4 * k.length() + 60) bad.add(k);
                        else kept.put(k, w);
                    }
                    if (kept.isEmpty()) throw new IOException("Tidak ada satu pun kalimat yang cocok dengan kunci di contoh-en.json.");
                    JSONObject out = new JSONObject().put("nama", o.getString("nama").trim()).put("suara", o.optString("suara", code)).put("kata", new JSONObject(kept));
                    dir(c).mkdirs();
                    File f = new File(dir(c), code + ".json"), part = new File(f.getPath() + ".baru");
                    Files.write(part.toPath(), out.toString().getBytes(StandardCharsets.UTF_8));
                    Files.move(part.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                    more.append(' ').append(kept.size()).append(" dari ").append(en.size()).append(" kalimat dipakai.");
                    if (!bad.isEmpty()) more.append("\nIsiannya tidak sama atau jauh terlalu panjang (").append(bad.size()).append("), tampil dalam bahasa Inggris:\n- ").append(String.join("\n- ", bad.subList(0, Math.min(30, bad.size()))));
                    if (!missing.isEmpty()) more.append("\nBelum diterjemahkan (").append(missing.size()).append("):\n- ").append(String.join("\n- ", missing.subList(0, Math.min(30, missing.size()))));
                }
                choose(c, code);
                Widget.all(c, null);
                return "Bahasa aplikasi sekarang " + code + "." + more;
            }
        });
    }

    private static Map<String, String> ears(Context c) throws IOException, JSONException {
        Map<String, String> m = new HashMap<>();
        m.put("id", "");
        m.put("ms", "");
        for (Iterator<String> i = new JSONObject(asset(c, "dengar.json")).getJSONObject("model").keys(); i.hasNext(); ) m.put(i.next(), "");
        return m;
    }
}
