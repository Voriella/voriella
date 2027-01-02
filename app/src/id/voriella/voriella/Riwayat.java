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
import java.util.List;

/**
 * Percakapan yang bisa dibuka lagi: yang tampil di layar, satu berkas tiap percakapan. Yang diingat mesinnya ada di ruangnya sendiri
 * (/voriella/percakapan), dengan nama yang sama. Tanpa Android, supaya bisa diuji.
 */
final class Riwayat {
    static final int MOST = 300;
    private final File dir;

    Riwayat(File files) {
        dir = new File(files, "percakapan");
    }

    private File at(String session) {
        if (!session.matches("layar-[0-9]{1,19}")) throw new IllegalArgumentException("Percakapan tidak dikenal.");
        return new File(dir, session + ".json");
    }

    void save(String session, JSONArray items) throws IOException, JSONException {
        save(session, items, false);
    }

    /** local: pernah dijawab Gemma, jadi isinya tidak boleh ikut keluar dari HP tanpa diminta. */
    synchronized void save(String session, JSONArray items, boolean local) throws IOException, JSONException {
        String title = "";
        for (int i = 0; i < items.length() && title.isEmpty(); i++) if (items.getJSONObject(i).optString("j").equals("kamu")) {
            title = items.getJSONObject(i).optString("isi");
            JSONArray with = items.getJSONObject(i).optJSONArray("lampiran");
            if (title.isEmpty() && with != null && with.length() > 0) title = with.getJSONObject(0).optString("nama");
        }
        if (title.isEmpty()) return;
        title = title.replaceAll("\\s+", " ").trim();
        JSONObject o = new JSONObject().put("sesi", session).put("judul", title.length() > 80 ? title.substring(0, 79) + "…" : title).put("kapan", System.currentTimeMillis()).put("isi", items);
        if (local) o.put("lokal", true);
        File f = at(session), part = new File(f.getPath() + ".baru");
        dir.mkdirs();
        Files.write(part.toPath(), o.toString().getBytes(StandardCharsets.UTF_8));
        Files.move(part.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        File[] all = files();
        if (all.length <= MOST) return;
        java.util.Arrays.sort(all, java.util.Comparator.comparingLong(File::lastModified));
        for (int i = 0; i < all.length - MOST; i++) delete(all[i].getName().substring(0, all[i].getName().length() - 5));
    }

    /** Berkas pemberiannya, dipindahkan ke sebelah percakapannya dan terhapus bersamanya. Kembalinya namanya. */
    synchronized String file(String session, File from) throws IOException {
        at(session);
        dir.mkdirs();
        for (int n = 1; ; n++) {
            File f = new File(dir, session + "." + n + ".berkas");
            if (f.exists()) continue;
            Files.move(from.toPath(), f.toPath());
            return f.getName();
        }
    }

    /** Null bila namanya bukan buatan file(). */
    File file(String name) {
        return name.matches("layar-[0-9]{1,19}\\.[0-9]{1,6}\\.berkas") ? new File(dir, name) : null;
    }

    /** Gambar kecil dari lampiran, di sebelah percakapannya dan terhapus bersamanya. Kembalinya namanya. */
    synchronized String picture(String session, byte[] jpeg) throws IOException {
        at(session);
        dir.mkdirs();
        for (int n = 1; ; n++) {
            File f = new File(dir, session + "." + n + ".jpg");
            if (f.exists()) continue;
            Files.write(f.toPath(), jpeg);
            return f.getName();
        }
    }

    /** Null bila namanya bukan buatan picture(). */
    File picture(String name) {
        return name.matches("layar-[0-9]{1,19}\\.[0-9]{1,6}\\.jpg") ? new File(dir, name) : null;
    }

    /** Null bila tidak ada atau rusak. */
    synchronized JSONObject read(String session) {
        try {
            return new JSONObject(new String(Files.readAllBytes(at(session).toPath()), StandardCharsets.UTF_8));
        } catch (IOException | JSONException e) {
            return null;
        }
    }

    private File[] files() {
        File[] f = dir.listFiles((d, n) -> n.matches("layar-[0-9]{1,19}\\.json"));
        return f == null ? new File[0] : f;
    }

    /** Percakapan yang memuat semua katanya, terbaru dulu, dengan "cuplikan": tempat pertama yang cocok, di luar judulnya. */
    List<JSONObject> find(String words) {
        String[] want = plain(words).trim().split("\\s+");
        List<JSONObject> l = new ArrayList<>();
        for (JSONObject o : all()) {
            StringBuilder b = new StringBuilder(plain(o.optString("judul")));
            JSONArray a = o.optJSONArray("isi");
            String best = null;
            int most = 0;
            for (int i = 0; a != null && i < a.length(); i++) {
                JSONObject x = a.optJSONObject(i);
                if (x == null || x.optString("j").equals("langkah")) continue;
                String s = x.optString("isi"), low = plain(s);
                b.append('\n').append(low);
                int n = 0, at = -1;
                for (String w : want) {
                    int k = low.indexOf(w);
                    if (k < 0) continue;
                    n++;
                    if (at < 0 || k < at) at = k;
                }
                if (n > most) {
                    most = n;
                    best = around(s, at);
                }
            }
            String all = b.toString();
            boolean fits = true;
            for (String w : want) fits &= all.contains(w);
            if (!fits) continue;
            try {
                l.add(o.put("cuplikan", best == null ? "" : best));
            } catch (JSONException ignored) {
            }
        }
        return l;
    }

    /** Huruf kecil, sepanjang aslinya: tempatnya sama. */
    static String plain(String s) {
        StringBuilder b = new StringBuilder(s);
        for (int i = 0; i < b.length(); i++) b.setCharAt(i, Character.toLowerCase(b.charAt(i)));
        return b.toString();
    }

    private static String around(String s, int at) {
        int from = Math.max(0, at - 40), to = Math.min(s.length(), at + 90);
        while (from > 0 && from < at && !Character.isWhitespace(s.charAt(from - 1))) from++;
        return (from > 0 ? "…" : "") + s.substring(from, to).replaceAll("[*`#]+", "").replaceAll("\\s+", " ").trim() + (to < s.length() ? "…" : "");
    }

    /** Terbaru dulu. */
    synchronized List<JSONObject> all() {
        List<JSONObject> l = new ArrayList<>();
        for (File x : files()) {
            JSONObject o = read(x.getName().substring(0, x.getName().length() - 5));
            if (o != null) l.add(o);
        }
        l.sort((a, b) -> Long.compare(b.optLong("kapan"), a.optLong("kapan")));
        return l;
    }

    synchronized void delete(String session) {
        at(session).delete();
        File[] f = dir.listFiles((d, n) -> n.startsWith(session + ".") && (n.endsWith(".jpg") || n.endsWith(".berkas")));
        if (f != null) for (File x : f) x.delete();
    }

    synchronized void clear() {
        File[] f = dir.listFiles();
        if (f != null) for (File x : f) x.delete();
    }
}
