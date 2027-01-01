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
 * Pohon evolusi: akarnya (nomor 0) Voriella yang asli, tiap titik satu hasil ubahannya. Yang dipakai hanya satu, dipilih Pabrik saat menyala.
 * Kode sumber tiap titik ada di ruangnya sebagai cabang git; di sini hasil rakitnya. Tanpa Android, supaya bisa diuji.
 */
final class Pohon {
    static final int MOST = 60;
    /** Titik yang sedang berjalan, "nomor revisi"; kosong: yang asli. Diisi Pabrik. */
    static final String RUNS = "voriella.titik";
    static final String AT = "pohon", ACTIVE = "aktif", FALLS = "jatuh", FAILED = "gagal";
    private static final Object LOCK = new Object();

    static final class Titik {
        int id, parent, revision;
        /** wish: yang diminta pengguna. base: versi Voriella asalnya. */
        String name, wish, base;
        long made, changed;
    }

    private final File dir, list;

    Pohon(File files) {
        dir = new File(files, AT);
        list = new File(dir, "daftar.json");
    }

    /** Kode titik yang sedang berjalan, atau null bila yang asli. */
    static File running(File files) {
        String s = System.getProperty(RUNS, "");
        return s.isEmpty() ? null : new File(new File(files, AT), s.replace(' ', '-') + ".zip");
    }

    private JSONObject read() {
        try {
            if (list.isFile()) return new JSONObject(new String(Files.readAllBytes(list.toPath()), StandardCharsets.UTF_8));
        } catch (IOException | JSONException ignored) {
            // dianggap kosong; kodenya masih ada di ruangnya
        }
        return new JSONObject();
    }

    private void write(File f, String s) throws IOException {
        dir.mkdirs();
        File part = new File(f.getPath() + ".baru");
        Files.write(part.toPath(), s.getBytes(StandardCharsets.UTF_8));
        Files.move(part.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    private void write(List<Titik> all, int next) throws IOException {
        try {
            JSONArray a = new JSONArray();
            for (Titik t : all) a.put(new JSONObject().put("id", t.id).put("induk", t.parent).put("revisi", t.revision).put("nama", t.name).put("minta", t.wish).put("dasar", t.base).put("dibuat", t.made).put("diubah", t.changed));
            write(list, new JSONObject().put("berikut", next).put("titik", a).toString());
        } catch (JSONException e) {
            throw new IOException(e);
        }
    }

    /** Menurut urutan dibuatnya: induk selalu sebelum anaknya. */
    List<Titik> all() {
        List<Titik> l = new ArrayList<>();
        synchronized (LOCK) {
            JSONArray a = read().optJSONArray("titik");
            for (int i = 0; a != null && i < a.length(); i++) {
                JSONObject o = a.optJSONObject(i);
                if (o == null) continue;
                Titik t = new Titik();
                t.id = o.optInt("id");
                t.parent = o.optInt("induk");
                t.revision = o.optInt("revisi");
                t.name = o.optString("nama");
                t.wish = o.optString("minta");
                t.base = o.optString("dasar");
                t.made = o.optLong("dibuat");
                t.changed = o.optLong("diubah");
                l.add(t);
            }
        }
        return l;
    }

    private static Titik in(List<Titik> all, int id) {
        for (Titik t : all) if (t.id == id) return t;
        return null;
    }

    Titik get(int id) {
        return in(all(), id);
    }

    boolean leaf(int id) {
        for (Titik t : all()) if (t.parent == id) return false;
        return true;
    }

    /** Nomor untuk titik baru. Tidak pernah dipakai ulang, juga sesudah dihapus. */
    int next() throws IOException {
        synchronized (LOCK) {
            List<Titik> all = all();
            if (all.size() >= MOST) throw new IOException("Pohonnya sudah penuh: " + MOST + " titik. Hapus yang tidak dipakai dulu.");
            int n = Math.max(1, read().optInt("berikut", 1));
            write(all, n + 1);
            return n;
        }
    }

    File code(Titik t) {
        return new File(dir, t.id + "-" + t.revision + ".zip");
    }

    File picture(int id) {
        return new File(dir, id + ".jpg");
    }

    /** Titik baru, atau revisi baru dari titik yang belum punya anak. made: berkas sementara; dipindahkan dari sana. */
    Titik plant(int id, int parent, String name, String wish, String base, File made) throws IOException {
        synchronized (LOCK) {
            List<Titik> all = all();
            Titik t = in(all, id);
            long now = System.currentTimeMillis();
            if (t == null) {
                if (id < 1 || id >= read().optInt("berikut", 1)) throw new IOException("Titik " + id + " tidak dikenal. Mulai dengan evolusi_mulai.");
                if (parent != 0 && in(all, parent) == null) throw new IOException("Induknya, titik " + parent + ", sudah tidak ada.");
                t = new Titik();
                t.id = id;
                t.parent = parent;
                t.made = now;
                all.add(t);
            } else if (!leaf(id)) throw new IOException("Titik " + id + " sudah punya anak, jadi tidak bisa diubah. Buat cabang baru dari sana.");
            t.revision++;
            t.name = name;
            t.wish = wish;
            t.base = base;
            t.changed = now;
            dir.mkdirs();
            File to = code(t);
            // Android hanya mau menjalankan kode dari berkas yang tidak bisa ditulis.
            if (!made.setReadOnly()) throw new IOException("Berkasnya tidak bisa dikunci.");
            Files.move(made.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING);
            write(all, read().optInt("berikut", 1));
            sweep(t);
            return t;
        }
    }

    /** Revisi lamanya dibuang, kecuali yang sedang dipakai. */
    private void sweep(Titik t) {
        String used = active() == t.id ? now().replace(' ', '-') + ".zip" : "";
        File[] f = dir.listFiles((d, n) -> n.matches(t.id + "-[0-9]+\\.zip") && !n.equals(used) && !n.equals(code(t).getName()));
        if (f != null) for (File x : f) x.delete();
    }

    void remove(int id) throws IOException {
        synchronized (LOCK) {
            if (id == active()) throw new IOException("Titik yang sedang dipakai tidak bisa dihapus. Pakai yang lain dulu.");
            if (!leaf(id)) throw new IOException("Titik ini masih punya anak. Hapus anaknya dulu.");
            List<Titik> all = all();
            Titik t = in(all, id);
            if (t == null) return;
            all.remove(t);
            write(all, read().optInt("berikut", 1));
            File[] f = dir.listFiles((d, n) -> n.matches(id + "-[0-9]+\\.zip"));
            if (f != null) for (File x : f) x.delete();
            picture(id).delete();
        }
    }

    private String now() {
        try {
            File f = new File(dir, ACTIVE);
            return f.isFile() ? new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8).trim() : "";
        } catch (IOException e) {
            return "";
        }
    }

    /** Yang dipakai saat menyala lagi; 0: yang asli. */
    int active() {
        String s = now();
        return s.matches("[0-9]{1,6} [0-9]{1,6}") ? Integer.parseInt(s.substring(0, s.indexOf(' '))) : 0;
    }

    /** Yang dipakai sudah diubah, dan perubahannya baru terasa sesudah dibuka ulang. */
    boolean stale() {
        Titik t = get(active());
        return t != null && !now().equals(t.id + " " + t.revision);
    }

    /** Berlaku sesudah aplikasinya menyala lagi. */
    void use(int id) throws IOException {
        synchronized (LOCK) {
            new File(dir, FALLS).delete();
            new File(dir, FAILED).delete();
            if (id == 0) {
                new File(dir, ACTIVE).delete();
                return;
            }
            Titik t = get(id);
            if (t == null || !code(t).isFile()) throw new IOException("Hasil rakit titik ini tidak ada. Minta dirakit lagi.");
            write(new File(dir, ACTIVE), t.id + " " + t.revision);
            sweep(t);
        }
    }

    /** Nama titik yang gagal menyala sehingga Pabrik kembali ke yang asli, sekali saja; null bila tidak ada. */
    String failed() {
        File f = new File(dir, FAILED);
        if (!f.isFile()) return null;
        try {
            String s = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
            Titik t = s.matches("[0-9]{1,6} .*") ? get(Integer.parseInt(s.substring(0, s.indexOf(' ')))) : null;
            return t == null ? "?" : t.name;
        } catch (IOException e) {
            return "?";
        } finally {
            f.delete();
        }
    }

    void clear() {
        synchronized (LOCK) {
            File[] f = dir.listFiles();
            if (f != null) for (File x : f) x.delete();
        }
    }
}
