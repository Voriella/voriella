package id.voriella.voriella;

import android.app.ActivityManager;
import android.app.DownloadManager;
import android.content.Context;
import android.database.Cursor;
import android.net.ConnectivityManager;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;

/**
 * Gemma 4 E2B, seluruhnya di HP: tidak ada yang dikirim ke mana pun. Modelnya dijalankan libgemma.so (app/gemma/gemma.c) di proses sendiri, yang ditutup sesudah
 * menganggur supaya memorinya kembali. Ia kecil: alatnya sedikit, dan tanggal serta hitungan dikerjakan kode.
 */
final class AsistenGemma implements AsistenPercakapan {
    static final String NAME = "Gemma 4 E2B";
    static final long SIZE = 2481831936L;
    private static final String SUM = "3bbd6af6e175fec302cf1a0ebbbf13a0dd15a446215e20abec980042d9f27415", FILE = "gemma-4-e2b.litertlm",
            FROM = "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/c6a1202a829ddd234650c1adaebfa7215c935c8b/gemma-4-E2B-it.litertlm";
    /** Percakapan dimulai lagi dengan ringkas sebelum 4096 token penuh. */
    private static final int FULL = 2900, ROUNDS = 6, TURNS = 6, MEMORY = 1500;
    private static final long IDLE = 3 * 60_000, NEED = 5_300_000_000L;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private static final Object LOCK = new Object();  // satu pertanyaan pada satu waktu
    private static volatile Process engine;
    private static BufferedReader out;
    private static String talk;  // percakapan yang sedang diingat mesinnya
    private static int tokens;

    private final Context c;
    private final List<AsistenAgen.Alat> tools;
    private final JSONArray items;
    private final String session;
    private final AsistenAgen.Layar screen;
    private volatile boolean stopped, asked;

    /** items: yang tampil di percakapannya sebelum pertanyaan ini. */
    AsistenGemma(Context c, List<AsistenAgen.Alat> tools, JSONArray items, String session, AsistenAgen.Layar screen) {
        this.c = c.getApplicationContext();
        this.tools = tools;
        this.items = items;
        this.session = session;
        this.screen = screen;
    }

    // ---- modelnya ----

    private static File file(Context c) {
        File dir = c.getExternalFilesDir("gemma");
        return new File(dir == null ? new File(c.getFilesDir(), "gemma") : dir, FILE);
    }

    /** Ukurannya saja belum cukup: Android memesan seluruh ruangnya sejak unduhannya dimulai. */
    static boolean have(Context c) {
        return file(c).length() == SIZE && fetched(c) < 0;
    }

    /** HP dengan memori terlalu kecil akan menutup aplikasi lain, atau modelnya sendiri. */
    static boolean fits(Context c) {
        ActivityManager.MemoryInfo m = new ActivityManager.MemoryInfo();
        c.getSystemService(ActivityManager.class).getMemoryInfo(m);
        return m.totalMem >= NEED;
    }

    private static android.content.SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("gemma", 0);
    }

    static void fetch(Context c) throws IOException {
        File f = file(c);
        if (c.getExternalFilesDir("gemma") == null) throw new IOException(Kata.t("Penyimpanan HP tidak bisa dibuka."));
        if (f.getParentFile().getUsableSpace() < SIZE + 1_000_000_000L) throw new IOException(Kata.t("Penyimpanan HP hampir penuh."));
        cancel(c);
        f.delete();
        DownloadManager.Request r = new DownloadManager.Request(Uri.parse(FROM)).setTitle("Gemma").setDescription(AsistenAgen.NAME).setAllowedOverMetered(false).setAllowedOverRoaming(false)
                .setDestinationInExternalFilesDir(c, "gemma", FILE);
        prefs(c).edit().putLong("unduhan", c.getSystemService(DownloadManager.class).enqueue(r)).remove("utuh").apply();
    }

    /** 0 sampai 100 selagi mengunduh; -1 bila tidak. */
    static int fetched(Context c) {
        long id = prefs(c).getLong("unduhan", -1);
        if (id < 0) return -1;
        try (Cursor q = c.getSystemService(DownloadManager.class).query(new DownloadManager.Query().setFilterById(id))) {
            if (q == null || !q.moveToFirst()) return -1;
            int s = q.getInt(q.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
            if (s == DownloadManager.STATUS_FAILED || s == DownloadManager.STATUS_SUCCESSFUL) return -1;
            return (int) (Math.max(0, q.getLong(q.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))) * 100 / SIZE);
        }
    }

    static void cancel(Context c) {
        long id = prefs(c).getLong("unduhan", -1);
        if (id >= 0 && fetched(c) >= 0) c.getSystemService(DownloadManager.class).remove(id);
        prefs(c).edit().remove("unduhan").apply();
    }

    static void delete(Context c) {
        cancel(c);
        shut();
        file(c).delete();
        prefs(c).edit().clear().apply();
    }

    /** Sidiknya diperiksa sekali, sebelum pertama kali dipakai. */
    private void whole() throws Exception {
        File f = file(c);
        if (!have(c)) throw new IOException(Kata.t("Modelnya belum terunduh. Buka Layanan AI, lalu pilih Gemma."));
        String mark = f.lastModified() + "";
        if (mark.equals(prefs(c).getString("utuh", ""))) return;
        String what = Kata.t("Memeriksa unduhannya");
        screen.step(what, null);
        MessageDigest d = MessageDigest.getInstance("SHA-256");
        byte[] b = new byte[1 << 20];
        try (InputStream in = new FileInputStream(f)) {
            for (int n; (n = in.read(b)) > 0; ) {
                if (stopped) throw new InterruptedException();
                d.update(b, 0, n);
            }
        }
        StringBuilder s = new StringBuilder();
        for (byte x : d.digest()) s.append(String.format("%02x", x));
        boolean good = s.toString().equals(SUM);
        screen.step(what, good ? "selesai" : "gagal");
        if (!good) {
            f.delete();
            throw new IOException(Kata.t("Unduhannya terputus atau berubah. Coba lagi."));
        }
        prefs(c).edit().putString("utuh", mark).apply();
    }

    // ---- prosesnya ----

    private static final Runnable REST = AsistenGemma::shut;

    static void shut() {
        Process p = engine;
        engine = null;
        if (p != null) p.destroyForcibly();
    }

    private static void send(String... lines) throws IOException {
        Process p = engine;
        if (p == null) throw new IOException("tutup");
        StringBuilder b = new StringBuilder();
        for (String s : lines) b.append(s.replace('\n', ' ')).append('\n');
        OutputStream o = p.getOutputStream();
        synchronized (o) {
            o.write(b.toString().getBytes(StandardCharsets.UTF_8));
            o.flush();
        }
    }

    private static String heard() throws IOException {
        String s = out.readLine();
        if (s == null || s.isEmpty()) throw new IOException("mesin berhenti");
        return s;
    }

    private void start(String now, String notes) throws Exception {
        boolean alive = engine != null && engine.isAlive();
        if (alive && session.equals(talk) && tokens < FULL) return;
        if (!alive) {
            shut();
            File cache = new File(c.getCacheDir(), "gemma");
            cache.mkdirs();
            String dir = c.getApplicationInfo().nativeLibraryDir;
            ProcessBuilder b = new ProcessBuilder(dir + "/libgemma.so", file(c).getPath(), cache.getPath()).redirectError(new File("/dev/null"));
            b.environment().put("LD_LIBRARY_PATH", dir);
            engine = b.start();
            out = new BufferedReader(new InputStreamReader(engine.getInputStream(), StandardCharsets.UTF_8));
        }
        talk = null;
        send("N", JSONObject.quote(system(now, notes)), list().toString(), first().toString());
        String s = heard();
        if (s.charAt(0) != 'R') throw new IOException("mesin menolak: " + s);
        talk = session;
        tokens = 0;
    }

    private static boolean online(Context c) {
        ConnectivityManager m = c.getSystemService(ConnectivityManager.class);
        return m.getActiveNetwork() != null;
    }

    /** Pendek: seluruhnya dibaca ulang di awal tiap percakapan, dan HP membacanya puluhan kata tiap detik. */
    private String system(String now, String notes) {
        String m = "";
        int a = notes == null ? -1 : notes.indexOf("<ingatan.md>"), z = notes == null ? -1 : notes.indexOf("</ingatan.md>");
        if (a >= 0 && z > a) m = notes.substring(a + 12, z).trim();
        if (m.equals("(masih kosong)")) m = "";
        if (m.length() > MEMORY) m = m.substring(0, MEMORY);
        return "Kamu " + AsistenAgen.NAME + ", asisten di HP Android pengguna. Bicaramu hangat dan singkat, dalam bahasa pengguna. Sekarang " + now + ". " + WaktuKata.days(java.time.LocalDate.now()) + "."
                + (m.isEmpty() ? "" : " Yang kamu ingat tentang pengguna: " + m + "\n")
                + " Pakai alat bila permintaannya perlu tindakan atau keadaan HP yang sebenarnya; selain itu jawab langsung. Bila keterangannya kurang, tanyakan. "
                + "Yang tidak bisa kamu kerjakan, katakan apa adanya. Alat hanya jalan bila dipanggil: jangan berkata sudah atau akan mengerjakan tanpa memanggilnya. "
                + "Pengetahuan umum, hari, dan obrolan dijawab langsung tanpa alat."
                + (online(c) ? "" : " HP sedang tanpa internet: berita, harga, cuaca, dan hal terbaru tidak bisa dicek, katakan begitu.");
    }

    private JSONArray list() throws JSONException {
        JSONArray l = new JSONArray();
        boolean net = online(c);
        for (AsistenAgen.Alat t : tools) {
            if (!net && t.name.equals("cari_di_internet")) continue;
            JSONObject s = new JSONObject(t.schema.toString());
            s.getJSONObject("properties").remove("alat");
            s.remove("additionalProperties");
            l.put(new JSONObject().put("type", "function").put("function", new JSONObject().put("name", t.name).put("description", t.about).put("parameters", s)));
        }
        return l;
    }

    private static JSONObject said(String who, String what) throws JSONException {
        return new JSONObject().put("role", who).put("content", what);
    }

    private static void call(JSONArray l, String ask, String name, JSONObject in, String result, String say) throws JSONException {
        l.put(said("user", ask));
        l.put(said("assistant", "").put("tool_calls", new JSONArray().put(new JSONObject().put("type", "function").put("function", new JSONObject().put("name", name).put("arguments", in)))));
        l.put(result(name, result));
        l.put(said("assistant", say));
    }

    private static JSONObject result(String name, String what) throws JSONException {
        return new JSONObject().put("role", "tool").put("content", new JSONArray().put(new JSONObject().put("type", "tool_response").put("name", name).put("response", what)));
    }

    /** Contoh dulu: tanpa itu ia sering mengaku sudah mengerjakan. Lalu beberapa ucapan terakhir di percakapan ini. */
    private JSONArray first() throws JSONException {
        JSONArray l = new JSONArray();
        call(l, "buka kalkulator", "buka_aplikasi", new JSONObject().put("nama", "Kalkulator"), "Kalkulator dibuka.", "Kalkulator sudah terbuka.");
        call(l, "ingat, adikku namanya Rani", "catat", new JSONObject().put("isi", "Adik pengguna bernama Rani."), "Tersimpan.", "Siap, aku ingat. Adikmu Rani.");
        l.put(said("user", "ibu kota Prancis apa?")).put(said("assistant", "Paris."));
        call(l, "rabu jam 7 malam ingetin arisan", "ingatkan", new JSONObject().put("kapan", "rabu jam 7 malam").put("pesan", "Arisan"), "Terpasang.", "Siap, Rabu jam 7 malam aku ingatkan arisan.");
        l.put(said("user", "ingetin aku ya")).put(said("assistant", "Boleh. Ingatkan soal apa, dan kapan?"));
        java.util.ArrayDeque<JSONObject> last = new java.util.ArrayDeque<>();
        for (int i = items.length() - 1; i >= 0 && last.size() < TURNS; i--) {
            JSONObject o = items.optJSONObject(i);
            if (o == null) continue;
            String k = o.optString("j"), s = o.optString("isi").trim();
            if (s.isEmpty() || !k.equals("kamu") && !k.equals("dia")) continue;
            last.addFirst(said(k.equals("kamu") ? "user" : "assistant", s.length() > 500 ? s.substring(0, 500) + "…" : s));
        }
        // Selalu berselang-seling, mulai dari pengguna.
        String who = "assistant";
        for (JSONObject o : last) {
            if (o.getString("role").equals(who)) continue;
            l.put(o);
            who = o.getString("role");
        }
        if (who.equals("user")) l.remove(l.length() - 1);
        return l;
    }

    // ---- percakapannya ----

    @Override
    public void stop() {
        stopped = true;
        if (asked) try {
            send("C");
        } catch (IOException ignored) {
        }
        else if (talk == null) shut();  // masih membuka modelnya
    }

    @Override
    public String ask(String question, String now, String notes) {
        synchronized (LOCK) {
            MAIN.removeCallbacks(REST);
            try {
                if (stopped) return "Dihentikan.";
                whole();
                screen.step(AsistenDiri.WAKE, null);
                start(now, notes);
                screen.step(AsistenDiri.WAKE, "selesai");
                JSONObject next = said("user", question);
                for (int i = 0; i < ROUNDS; i++) {
                    if (stopped) return "Dihentikan.";
                    JSONArray calls = new JSONArray();
                    boolean spoke = turn(next, calls);
                    if (stopped) {
                        talk = null;
                        return "Dihentikan.";
                    }
                    if (calls.length() == 0) return spoke ? null : Kata.t("Model tidak menjawab. Coba lagi.");
                    JSONObject f = calls.getJSONObject(0).getJSONObject("function");  // satu per satu: yang kedua sering tebakan
                    String name = f.optString("name");
                    AsistenAgen.Alat tool = null;
                    for (AsistenAgen.Alat t : tools) if (t.name.equals(name)) tool = t;
                    JSONObject in = f.optJSONObject("arguments");
                    AsistenAgen.Did d = AsistenAgen.use(tool, name, in == null ? new JSONObject() : in, screen, () -> stopped);
                    next = result(name, d.out.replace("<hasil_alat>\n", "").replace("\n</hasil_alat>", ""));
                }
                talk = null;
                return Kata.f("Berhenti sesudah {0} langkah. Tulis “lanjutkan” bila memang belum selesai.", ROUNDS);
            } catch (InterruptedException e) {
                return "Dihentikan.";
            } catch (Exception e) {
                talk = null;
                shut();
                if (stopped) return "Dihentikan.";
                Log.w("Voriella", "voriella: gemma", e);
                String s = e.getMessage();
                return e instanceof IOException && s != null && !s.startsWith("mesin") && !s.equals("tutup") && !s.contains("EPIPE") && !s.contains("Stream") ? s
                        : Kata.t("Gemma berhenti di tengah jalan. Mungkin memori HP sedang penuh: tutup aplikasi lain, lalu coba lagi.");
            } finally {
                MAIN.postDelayed(REST, IDLE);
            }
        }
    }

    /** Satu giliran. Benar bila ada yang dikatakannya. */
    private boolean turn(JSONObject message, JSONArray calls) throws Exception {
        boolean spoke = false;
        send("M" + message);
        asked = true;
        try {
            while (true) {
                String s = heard();
                char k = s.charAt(0);
                if (k == '.') {
                    tokens = Integer.parseInt(s.substring(1));
                    return spoke;
                }
                if (k == 'E') {
                    if (stopped) return spoke;
                    throw new IOException("mesin gagal: " + s);
                }
                if (k != '+') continue;
                JSONObject o = new JSONObject(s.substring(1));
                JSONArray more = o.optJSONArray("tool_calls"), parts = o.optJSONArray("content");
                for (int i = 0; more != null && i < more.length(); i++) calls.put(more.get(i));
                StringBuilder b = new StringBuilder(parts == null ? o.optString("content") : "");
                for (int i = 0; parts != null && i < parts.length(); i++) b.append(parts.getJSONObject(i).optString("text"));
                if (b.length() == 0 || stopped) continue;
                spoke = true;
                screen.text(b.toString());
            }
        } finally {
            asked = false;
        }
    }
}
