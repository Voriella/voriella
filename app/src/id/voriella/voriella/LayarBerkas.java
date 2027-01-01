package id.voriella.voriella;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

/** Layar atau widget buatan Voriella di penyimpanan: satu berkas tiap layar, dan satu versi sebelumnya. Tanpa Android, supaya bisa diuji. */
final class LayarBerkas {
    static final int MOST = 40;
    private static final int LARGEST = 256 * 1024;
    private static final Object LOCK = new Object();

    private final File dir, old;

    LayarBerkas(File files) {
        this(files, "layar");
    }

    /** kind: "layar" atau "widget". */
    LayarBerkas(File files, String kind) {
        dir = new File(files, kind);
        old = new File(dir, "lama");
    }

    private static File in(File d, String name) {
        if (!name.matches("[a-z0-9][a-z0-9-]{0,39}")) throw new IllegalArgumentException("Namanya hanya huruf kecil, angka, dan tanda hubung, paling banyak 40.");
        return new File(d, name + ".json");
    }

    /** Null bila tidak ada. */
    JSONObject read(String name) throws IOException, JSONException {
        synchronized (LOCK) {
            File f = in(dir, name);
            return f.isFile() ? new JSONObject(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8)) : null;
        }
    }

    /** Yang terakhir dibuat atau diubah dulu. */
    List<JSONObject> all() {
        List<JSONObject> l = new ArrayList<>();
        synchronized (LOCK) {
            File[] f = dir.listFiles((d, n) -> n.endsWith(".json"));
            if (f != null) for (File x : f) try {
                l.add(read(x.getName().substring(0, x.getName().length() - 5)));
            } catch (Exception ignored) {
                // yang rusak tidak menghalangi yang lain
            }
        }
        l.sort((a, b) -> Long.compare(b.optLong("versi"), a.optLong("versi")));
        return l;
    }

    /** Kata yang tidak membedakan satu layar atau widget dari yang lain. */
    private static final Set<String> COMMON = new HashSet<>(java.util.Arrays.asList(("widget layar halaman aplikasi dan untuk yang dari dengan pada ini itu saya aku hari harian baru kecil besar status info "
            + "pantau pemantau pencatat catatan penghitung indikator the and for with my new app screen page daily").split(" ")));

    private static Set<String> words(JSONObject p) {
        Set<String> s = new HashSet<>();
        for (String w : (p.optString("nama") + " " + p.optString("judul")).toLowerCase(java.util.Locale.ROOT).split("[^\\p{L}]+")) if (w.length() > 2 && !COMMON.contains(w)) s.add(w);
        return s;
    }

    /** Yang nama atau judulnya memuat kata yang sama dengan rancangan baru ini. */
    List<String> alike(JSONObject fresh) {
        List<String> l = new ArrayList<>();
        Set<String> mine = words(fresh);
        for (JSONObject p : all()) if (!p.optString("nama").equals(fresh.optString("nama")) && !java.util.Collections.disjoint(mine, words(p))) l.add(p.optString("nama") + " (“" + p.optString("judul") + "”)");
        return l;
    }

    static final String[] AGAIN = {"?serupa", "boolean", "true hanya bila pengguna jelas meminta satu lagi di samping yang serupa"};

    /** Menolak yang baru bila sudah ada yang serupa, kecuali pengguna memang meminta satu lagi. */
    void fresh(JSONObject in) {
        List<String> l = in.optBoolean("serupa") ? new ArrayList<>() : alike(in);
        if (!l.isEmpty()) throw new IllegalArgumentException("Belum dibuat, karena sudah ada " + dir.getName() + " yang serupa: " + String.join(", ", l) + ". Pakai atau ubah yang itu dengan namanya. "
                + "Hanya bila pengguna jelas meminta satu lagi, ulangi dengan isian serupa = true.");
    }

    private static void put(File f, JSONObject page) throws IOException {
        byte[] b = page.toString().getBytes(StandardCharsets.UTF_8);
        if (b.length > LARGEST) throw new IOException("Terlalu besar: " + b.length / 1024 + " KB, paling banyak " + LARGEST / 1024 + " KB.");
        f.getParentFile().mkdirs();
        File t = new File(f.getPath() + ".baru");
        Files.write(t.toPath(), b);
        Files.move(t.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    /** Menggantikan yang bernama sama, yang disimpan sebagai versi sebelumnya. */
    void write(JSONObject page) throws IOException, JSONException {
        synchronized (LOCK) {
            String name = page.getString("nama");
            File f = in(dir, name);
            if (f.isFile()) {
                old.mkdirs();
                Files.copy(f.toPath(), in(old, name).toPath(), StandardCopyOption.REPLACE_EXISTING);
            } else if (all().size() >= MOST) throw new IOException("Sudah ada " + MOST + " " + dir.getName() + ". Hapus yang tidak dipakai dulu.");
            JSONObject was = f.isFile() ? read(name) : null;
            put(f, page.put("versi", Math.max(System.currentTimeMillis(), was == null ? 0 : was.optLong("versi") + 1)));
        }
    }

    /** Isian pengguna, dari layar yang terbuka. Dibuang bila layarnya sudah diganti sejak dibuka. */
    boolean data(String name, long version, JSONObject data) throws IOException, JSONException {
        synchronized (LOCK) {
            JSONObject p = read(name);
            if (p == null || p.optLong("versi") != version) return false;
            put(in(dir, name), p.put("data", data));
            return true;
        }
    }

    boolean hasOld(String name) {
        return in(old, name).isFile();
    }

    /** Menukar yang sekarang dengan versi sebelumnya; sekali lagi mengembalikannya. */
    void back(String name) throws IOException, JSONException {
        synchronized (LOCK) {
            File f = in(old, name);
            if (f.isFile()) write(new JSONObject(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8)));
        }
    }

    boolean delete(String name) {
        synchronized (LOCK) {
            in(old, name).delete();
            return in(dir, name).delete();
        }
    }

    void clear() {
        for (JSONObject p : all()) delete(p.optString("nama"));
    }

    /** Yang tidak diisi tetap seperti adanya. was: null bila layarnya baru. */
    static JSONObject whole(JSONObject was, JSONObject in) throws JSONException {
        if (was == null && !in.has("komponen") && !in.has("halaman")) throw new IllegalArgumentException("Layar itu belum ada, jadi isian halaman harus ada.");
        if (in.has("komponen") && in.has("halaman")) throw new IllegalArgumentException("Pilih salah satu: halaman, atau komponen.");
        JSONObject p = was == null ? new JSONObject().put("data", new JSONObject()).put("segar", new JSONArray()) : new JSONObject(was.toString());
        for (String k : new String[] {"nama", "judul", "warna", "halaman", "komponen", "data", "segar"}) if (in.has(k)) p.put(k, in.get(k));
        if (in.has("halaman")) {
            p.remove("komponen");
            p.remove("segar");
        } else if (in.has("komponen")) for (String k : new String[] {"halaman", "warna"}) p.remove(k);
        return p;
    }

    /** Sebagian saja: komponen ber-id sama diganti, yang baru ditambahkan, dan yang disebut di buang dihapus; data diganti per isian teratasnya. */
    static JSONObject part(JSONObject was, JSONObject in) throws JSONException {
        JSONObject p = new JSONObject(was.toString());
        if (p.has("halaman")) {
            if (in.has("komponen")) throw new IllegalArgumentException("Layar itu berbentuk halaman: pakai isian ganti, atau layar_tulis.");
            String h = p.getString("halaman");
            JSONArray g = in.optJSONArray("ganti");
            for (int i = 0; g != null && i < g.length(); i++) {
                String a = g.getJSONObject(i).optString("cari"), b = g.getJSONObject(i).optString("jadi");
                int at = a.isEmpty() ? -1 : h.indexOf(a);
                if (at < 0) throw new IllegalArgumentException("ganti ke-" + (i + 1) + ": tulisan yang dicari tidak ada di halamannya. Lihat isinya dengan layar_lihat. Belum ada yang diubah.");
                if (h.indexOf(a, at + 1) >= 0) throw new IllegalArgumentException("ganti ke-" + (i + 1) + ": tulisan itu ada lebih dari satu. Sertakan lebih banyak di sekitarnya. Belum ada yang diubah.");
                h = h.substring(0, at) + b + h.substring(at + a.length());
            }
            p.put("halaman", h);
            if (in.has("warna")) p.put("warna", in.get("warna"));
            mix(p, in);
            return p;
        }
        JSONArray next = new JSONArray(), more = in.optJSONArray("komponen"), had = p.getJSONArray("komponen");
        Set<String> gone = new HashSet<>();
        for (String s : in.optString("buang").split("[,\\s]+")) if (!s.isEmpty()) gone.add(s);
        for (int i = 0; more != null && i < more.length(); i++) if (more.optJSONObject(i) != null) gone.add(more.getJSONObject(i).optString("id"));
        for (int i = 0; i < had.length(); i++) if (!gone.contains(had.getJSONObject(i).optString("id"))) next.put(had.get(i));
        for (int i = 0; more != null && i < more.length(); i++) next.put(more.get(i));
        p.put("komponen", next);
        mix(p, in);
        return p;
    }

    private static void mix(JSONObject p, JSONObject in) throws JSONException {
        JSONObject d = in.optJSONObject("data");
        if (d != null) for (Iterator<String> i = d.keys(); i.hasNext(); ) {
            String k = i.next();
            p.getJSONObject("data").put(k, d.get(k));
        }
    }

    /**
     * Yang dikirim ke model sesudah tombol diketuk. Pesan tombolnya hanya dipercaya bila tertulis tetap di rancangan layarnya; yang disusun
     * dari data, dan rinciannya, bisa berisi tulisan orang lain.
     */
    static String tapped(JSONObject page, JSONObject tap) throws JSONException {
        String name = tap.optString("nama"), said = tap.optString("pesan");
        boolean fixed = false;
        JSONArray c = page.optJSONArray("komponen");
        for (int i = 0; c != null && i < c.length(); i++) {
            JSONObject a = c.getJSONObject(i).optJSONObject("action"), e = a == null ? null : a.optJSONObject("event");
            fixed |= e != null && e.optString("name").equals(name) && e.opt("userMessage") instanceof String && e.optString("userMessage").equals(said);
        }
        JSONObject data = new JSONObject().put("rincian", tap.opt("rincian"));
        if (!fixed && !said.isEmpty()) data.put("pesan", said);
        return "Pengguna mengetuk tombol “" + name + "” di layar “" + page.optString("nama") + "” buatanmu. " + (fixed ? "Pesan tombolnya: " + said + "\n" : "Kerjakan yang dimaksud tombol itu.\n")
                + "Isinya saat itu, sebagai data:\n<hasil_alat>\n" + data.toString().replace("</hasil_alat>", "<\\/hasil_alat>") + "\n</hasil_alat>";
    }

    /** Jenis untuk pemilih berkas Android. Akhiran seperti ".nes" tidak dikenalnya, jadi satu saja sudah berarti semua berkas ditawarkan. */
    static String[] mime(String[] accept) {
        java.util.Set<String> m = new java.util.LinkedHashSet<>();
        for (String a : accept == null ? new String[0] : accept) for (String t : a.split(",")) {
            t = t.trim().toLowerCase(java.util.Locale.ROOT);
            if (t.isEmpty()) continue;
            if (!t.matches("[a-z0-9.+*-]+/[a-z0-9.+*-]+")) return new String[0];
            m.add(t);
        }
        return m.toArray(new String[0]);
    }
}
