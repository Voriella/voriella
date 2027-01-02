package id.voriella.voriella;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.appwidget.AppWidgetProviderInfo;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Rect;
import android.net.Uri;
import android.os.Bundle;
import android.os.PowerManager;
import android.util.Log;
import android.widget.RemoteViews;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Widget layar utama yang isinya rancangan Voriella (WidgetRancangan). Android hanya menerima gambar dan tempat ketuk: gambarnya dilukis di sini,
 * dan launcher yang memutar bingkai-bingkainya, jadi geraknya tidak memerlukan aplikasi ini.
 */
public abstract class Widget extends AppWidgetProvider {
    public static final class Kecil extends Widget { }

    public static final class Panjang extends Widget { }

    public static final class Lebar extends Widget { }

    public static final class Besar extends Widget { }

    static final Class<?>[] KINDS = {Kecil.class, Panjang.class, Lebar.class, Besar.class};  // urutannya sama dengan WidgetRancangan.SIZES
    private static final String TAP = "id.voriella.voriella.KETUK", PLACED = "id.voriella.voriella.TERPASANG";
    /** Melukis dan mengubah data, berurutan. Program di ruangnya bisa lama, jadi terpisah. */
    private static final ExecutorService BRUSH = Executors.newSingleThreadExecutor(), TOOLS = Executors.newSingleThreadExecutor();
    private static final Map<Integer, String> SHOWN = new HashMap<>();
    private static final Set<String> RUNNING = new HashSet<>();
    private static boolean watching;

    // ---- Yang dipanggil Android ----

    @Override
    public void onUpdate(Context c, AppWidgetManager m, int[] ids) {
        watch(c);
        String wanted = prefs(c).getString("dipasang", null);
        for (int id : ids) {
            // Launcher yang tidak mengabarkan hasil pemasangannya: yang baru muncul sesudah diminta adalah yang diminta.
            if (name(c, id) == null && wanted != null && System.currentTimeMillis() - prefs(c).getLong("dipasang_kapan", 0) < 120_000) assign(c, id, wanted);
            draw(c, id, true);
        }
        due(c);
    }

    @Override
    public void onAppWidgetOptionsChanged(Context c, AppWidgetManager m, int id, Bundle o) {
        draw(c, id, true);
    }

    @Override
    public void onDeleted(Context c, int[] ids) {
        SharedPreferences.Editor e = prefs(c).edit();
        for (int id : ids) e.remove("id" + id);
        e.apply();
    }

    /** Tidak diekspor: hanya surat izin (PendingIntent) dari widget kita sendiri yang sampai ke sini. */
    public static final class Ketuk extends BroadcastReceiver {
        @Override
        public void onReceive(Context c, Intent i) {
            Context app = c.getApplicationContext();
            int id = i.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0);
            if (PLACED.equals(i.getAction())) {
                if (id != 0) assign(app, id, i.getStringExtra("nama"));
                draw(app, id, true);
                due(app);
                return;
            }
            if (!TAP.equals(i.getAction())) return;
            PendingResult p = goAsync();
            BRUSH.execute(() -> {
                try {
                    tapped(app, i);
                } catch (Exception e) {
                    Log.w("Voriella", "widget: ketukan", e);
                } finally {
                    p.finish();
                }
            });
        }
    }

    /** Jam dan layar menyala hanya dikabarkan ke proses yang sedang hidup. Tanpa itu, Android membangunkannya tiap setengah jam. */
    static synchronized void watch(Context any) {
        if (watching) return;
        watching = true;
        Context c = any.getApplicationContext();
        IntentFilter f = new IntentFilter(Intent.ACTION_TIME_TICK);
        f.addAction(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_TIME_CHANGED);
        f.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        f.addAction(Intent.ACTION_POWER_CONNECTED);
        f.addAction(Intent.ACTION_POWER_DISCONNECTED);
        c.registerReceiver(new BroadcastReceiver() {
            @Override
            public void onReceive(Context x, Intent i) {
                if (!c.getSystemService(PowerManager.class).isInteractive()) return;
                all(c, null);
                due(c);
            }
        }, f);
    }

    // ---- Yang mana menampilkan apa ----

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("widget", Context.MODE_PRIVATE);
    }

    static LayarBerkas files(Context c) {
        return new LayarBerkas(c.getFilesDir(), "widget");
    }

    static String name(Context c, int id) {
        return prefs(c).getString("id" + id, null);
    }

    static void assign(Context c, int id, String name) {
        prefs(c).edit().putString("id" + id, name).remove("dipasang").apply();
    }

    static int[] ids(Context c) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        java.util.stream.IntStream.Builder b = java.util.stream.IntStream.builder();
        for (Class<?> k : KINDS) for (int id : m.getAppWidgetIds(new ComponentName(c, k))) b.add(id);
        return b.build().toArray();
    }

    /** Id widget yang menampilkan rancangan ini; 0 bila belum dipasang. */
    static int placed(Context c, String name) {
        for (int id : ids(c)) if (name.equals(name(c, id))) return id;
        return 0;
    }

    /** Ukurannya di layar utama, dalam dp. */
    static int[] size(Context c, int id) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        Bundle o = m.getAppWidgetOptions(id);
        int w = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH), h = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT);
        AppWidgetProviderInfo i = m.getAppWidgetInfo(id);
        float d = c.getResources().getDisplayMetrics().density;
        if (w <= 0) w = i == null ? 160 : Math.round(i.minWidth / d);
        if (h <= 0) h = i == null ? 160 : Math.round(i.minHeight / d);
        if (i != null) for (int k = 0; k < KINDS.length; k++) if (i.provider.getClassName().equals(KINDS[k].getName())) prefs(c).edit().putInt("lebar" + k, w).putInt("tinggi" + k, h).apply();
        return new int[] {w, h};
    }

    /** Ukuran nyata jenis ini di HP ini, dari yang pernah dipasang; bila belum pernah, perkiraan. */
    static int[] usual(Context c, String size) {
        int k = WidgetRancangan.SIZES.indexOf(size);
        int[][] guess = {{160, 170}, {340, 80}, {340, 170}, {340, 350}};
        return new int[] {prefs(c).getInt("lebar" + k, guess[Math.max(0, k)][0]), prefs(c).getInt("tinggi" + k, guess[Math.max(0, k)][1])};
    }

    // ---- Hasil program di ruangnya, disimpan supaya selalu ada yang ditampilkan ----

    private static File liveFile(Context c, String name) {
        return new File(new File(c.getFilesDir(), "widget-langsung"), name + ".json");
    }

    static synchronized JSONObject live(Context c, String name) {
        try {
            return new JSONObject(new String(Files.readAllBytes(liveFile(c, name).toPath()), StandardCharsets.UTF_8));
        } catch (IOException | JSONException e) {
            return new JSONObject();
        }
    }

    private static synchronized void live(Context c, String name, String to, Object got, String wrong) throws IOException, JSONException {
        JSONObject l = live(c, name);
        for (String k : new String[] {"langsung", "gagal", "diperbarui", "dicoba"}) if (l.optJSONObject(k) == null) l.put(k, new JSONObject());
        long now = System.currentTimeMillis();
        l.getJSONObject("dicoba").put(to, now);
        if (wrong == null) {
            l.getJSONObject("langsung").put(to, got);
            l.getJSONObject("diperbarui").put(to, now);
            l.getJSONObject("gagal").remove(to);
        } else l.getJSONObject("gagal").put(to, wrong);
        byte[] b = l.toString().getBytes(StandardCharsets.UTF_8);
        if (b.length > 3 << 20) throw new IOException("Hasil programnya lebih dari 3 MB.");
        File f = liveFile(c, name), t = new File(f.getPath() + ".baru");
        f.getParentFile().mkdirs();
        Files.write(t.toPath(), b);
        Files.move(t.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    /** Menjalankan satu program dan menyimpan hasilnya. Null bila berhasil. */
    static String run(Context c, String name, JSONObject what) {
        String to = what.optString("ke"), wrong = null;
        try {
            try {
                live(c, name, to, LayarWeb.tool(c, what.optString("jalankan"), what.opt("masukan")), null);
            } catch (Exception e) {
                wrong = e.getMessage() == null ? e.toString() : e.getMessage();
                live(c, name, to, null, wrong);
            }
        } catch (IOException | JSONException e) {
            wrong = e.getMessage();
        }
        return wrong;
    }

    static void forget(Context c, String name) {
        files(c).delete(name);
        liveFile(c, name).delete();
        all(c, name);
    }

    private static void later(Context c, String name, JSONObject what) {
        String key = name + "/" + what.optString("jalankan") + "/" + what.opt("masukan");
        synchronized (RUNNING) {
            if (!RUNNING.add(key)) return;
        }
        TOOLS.execute(() -> {
            try {
                String wrong = run(c, name, what);
                if (wrong != null) Log.i("Voriella", "widget " + name + ": " + wrong);
            } finally {
                synchronized (RUNNING) {
                    RUNNING.remove(key);
                }
                all(c, name);
            }
        });
    }

    /** Program yang sudah waktunya. Hanya selagi layar HP menyala: tidak ada yang melihatnya di waktu lain. */
    static void due(Context c) {
        BRUSH.execute(() -> {
            if (!c.getSystemService(PowerManager.class).isInteractive()) return;
            Set<String> names = new HashSet<>();
            for (int id : ids(c)) if (name(c, id) != null) names.add(name(c, id));
            for (String n : names) try {
                JSONObject d = files(c).read(n);
                if (d != null) refresh(c, d, false);
            } catch (IOException | JSONException e) {
                Log.w("Voriella", "widget: segar", e);
            }
        });
    }

    static void refresh(Context c, JSONObject d, boolean now) throws JSONException {
        JSONObject tried = live(c, d.getString("nama")).optJSONObject("dicoba");
        JSONArray s = d.getJSONArray("segar");
        for (int k = 0; k < s.length(); k++) {
            JSONObject o = s.getJSONObject(k);
            long ago = System.currentTimeMillis() - (tried == null ? 0 : tried.optLong(o.getString("ke")));
            if (now || ago < 0 || ago >= o.getLong("setiap") * 1000 - 5000) {
                JSONObject what = new JSONObject(o.toString());
                what.remove("setiap");
                later(c, d.getString("nama"), what);
            }
        }
    }

    // ---- Ketukan ----

    private static void tapped(Context c, Intent i) throws IOException, JSONException {
        JSONObject run = applied(c, i);
        if (run == null) return;
        String name = i.getStringExtra("nama");
        if (run.has("jalankan")) later(c, name, run);
        if (run.optBoolean("segarkan")) refresh(c, files(c).read(name), true);
    }

    /** Ketukan yang programnya perlu lokasi. Selesai sesudah hasilnya tampil; pesan untuk pengguna bila gagal, atau null. */
    static String located(Context c, Intent i, java.util.concurrent.Callable<JSONObject> place) throws Exception {
        JSONObject run = BRUSH.submit(() -> applied(c, i)).get();
        if (run == null || !run.has("jalankan")) return null;
        String name = i.getStringExtra("nama"), wrong;
        run.remove("lokasi");
        try {
            JSONObject in = run.optJSONObject("masukan");
            run.put("masukan", (in == null ? new JSONObject() : in).put("lokasi", place.call()));
            wrong = TOOLS.submit(() -> run(c, name, run)).get();
        } catch (IOException e) {
            wrong = e.getMessage();
            live(c, name, run.optString("ke"), null, wrong);
        }
        all(c, name);
        return wrong;
    }

    /** Mengubah datanya menurut ketukan. Hasilnya yang masih harus dijalankan, atau null. */
    private static JSONObject applied(Context c, Intent i) throws IOException, JSONException {
        String name = i.getStringExtra("nama");
        LayarBerkas f = files(c);
        JSONObject d = name == null ? null : f.read(name);
        if (d == null || d.optLong("versi") != i.getLongExtra("versi", 0)) {
            all(c, name);
            return null;
        }
        JSONObject had = new JSONObject(d.toString());
        JSONObject run = WidgetRancangan.tap(d, WidgetRancangan.env(d, live(c, name), LayarWeb.phone(c), System.currentTimeMillis()), i.getStringExtra("letak"), i.getStringExtra("baris"), i.getIntExtra("tanda", 0));
        if (run == null) {
            all(c, name);
            return null;
        }
        if (!had.getJSONObject("data").toString().equals(d.getJSONObject("data").toString())) f.data(name, d.getLong("versi"), d.getJSONObject("data"));
        all(c, name);
        return run;
    }

    // ---- Menampilkan ----

    /** name null: semuanya. */
    static void all(Context c, String name) {
        for (int id : ids(c)) if (name == null || name.equals(name(c, id))) draw(c, id, false);
    }

    /** force: juga bila isinya sama, misalnya sesudah launcher menyala lagi. */
    static void draw(Context any, int id, boolean force) {
        Context c = any.getApplicationContext();
        if (id == 0) return;
        BRUSH.execute(() -> {
            try {
                put(c, id, force);
            } catch (Exception | OutOfMemoryError e) {
                Log.w("Voriella", "widget " + id, e);
                try {
                    AppWidgetManager.getInstance(c).updateAppWidget(id, empty(c, id, Kata.t("Widget ini bermasalah. Ketuk untuk mengaturnya.")));
                } catch (RuntimeException ignored) {
                }
            }
        });
    }

    private static void put(Context c, int id, boolean force) throws IOException, JSONException {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        String name = name(c, id);
        JSONObject d = name == null ? null : files(c).read(name);
        if (d == null) {
            SHOWN.remove(id);
            m.updateAppWidget(id, empty(c, id, name == null ? Kata.t("Ketuk untuk memilih isinya") : Kata.t("Rancangannya sudah dihapus. Ketuk untuk memilih yang lain.")));
            return;
        }
        int[] dp = size(c, id);
        float density = c.getResources().getDisplayMetrics().density;
        int w = Math.max(40, Math.min(1600, Math.round(dp[0] * density))), h = Math.max(40, Math.min(2400, Math.round(dp[1] * density)));
        WidgetLukis.Hasil r = WidgetLukis.paint(c, d, live(c, name), w, h, force ? null : SHOWN.get(id));
        if (r == null) return;
        m.updateAppWidget(id, views(c, id, d, r, w, h));
        SHOWN.put(id, r.mark);
    }

    private static PendingIntent choose(Context c, int id) {
        return PendingIntent.getActivity(c, id, WidgetActivity.of(c, id).setData(Uri.parse("voriella:widget/" + id)), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static RemoteViews empty(Context c, int id, String says) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget_kosong);
        v.setTextViewText(R.id.tulisan, says);
        v.setOnClickPendingIntent(R.id.widget, choose(c, id));
        return v;
    }

    private static RemoteViews picture(Context c, int layout, Rect at, int w, int h) {
        RemoteViews v = new RemoteViews(c.getPackageName(), layout);
        v.setViewPadding(R.id.tempat, at.left, at.top, w - at.right, h - at.bottom);
        return v;
    }

    static RemoteViews views(Context c, int id, JSONObject d, WidgetLukis.Hasil r, int w, int h) throws JSONException {
        RemoteViews all = new RemoteViews(c.getPackageName(), R.layout.widget);
        all.removeAllViews(R.id.widget);  // launcher memakai lagi tampilan yang lama
        all.setContentDescription(R.id.widget, d.optString("judul") + (r.words.isEmpty() ? "" : ". " + r.words));
        all.setOnClickPendingIntent(R.id.widget, choose(c, id));
        for (int k = 0; k < 3; k++) {
            if (k == 1) {
                if (r.frames.isEmpty()) continue;
                RemoteViews v = picture(c, R.layout.widget_gerak, r.moving, w, h);
                v.setInt(R.id.putar, "setFlipInterval", r.each);
                for (android.graphics.Bitmap b : r.frames) {
                    RemoteViews one = new RemoteViews(c.getPackageName(), R.layout.widget_bingkai);
                    one.setImageViewBitmap(R.id.gambar, b);
                    v.addView(R.id.putar, one);
                }
                all.addView(R.id.widget, v);
                continue;
            }
            WidgetLukis.Lapis l = k == 0 ? r.below : r.above;
            if (l == null) continue;
            RemoteViews v = picture(c, R.layout.widget_gambar, l.at, w, h);
            v.setImageViewBitmap(R.id.gambar, l.picture);
            all.addView(R.id.widget, v);
        }
        int n = 0;
        for (WidgetRancangan.Titik t : r.taps) {
            if (n >= 60) break;
            Rect at = new Rect(Math.round(r.left + t.left * r.scale), Math.round(r.top + t.top * r.scale), Math.round(r.left + t.right * r.scale), Math.round(r.top + t.bottom * r.scale));
            // Sasaran yang kecil diperbesar sampai 40 dp; yang digambar belakangan menang bila bertumpuk.
            int least = Math.round(40 * c.getResources().getDisplayMetrics().density), mx = Math.max(0, least - at.width()) / 2, my = Math.max(0, least - at.height()) / 2;
            if (t.rows.isEmpty()) at.inset(-mx, -my);
            if (!at.intersect(0, 0, w, h)) continue;
            RemoteViews v = picture(c, R.layout.widget_ketuk, at, w, h);
            if (!t.label.isEmpty()) v.setContentDescription(R.id.ketuk, t.label);
            v.setOnClickPendingIntent(R.id.ketuk, action(c, id, d, t, n++));
            all.addView(R.id.widget, v);
        }
        return all;
    }

    private static PendingIntent action(Context c, int id, JSONObject d, WidgetRancangan.Titik t, int n) {
        Uri at = Uri.parse("voriella:ketuk/" + id + "/" + n);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;
        Intent open = t.does.has("layar") ? LayarActivity.of(c, t.does.optString("layar")) : t.does.has("tanya") ? AsistenActivity.of(c, t.does.optString("tanya")) : null;
        if (open != null) return PendingIntent.getActivity(c, 0, open.setData(at).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), flags);
        boolean place = t.does.optBoolean("lokasi");
        Intent tap = new Intent(c, place ? WidgetLokasi.class : Ketuk.class).setAction(TAP).setData(at).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id).putExtra("nama", d.optString("nama")).putExtra("versi", d.optLong("versi"))
                .putExtra("letak", t.path).putExtra("baris", t.rows).putExtra("tanda", t.mark);
        return place ? PendingIntent.getForegroundService(c, 0, tap, flags) : PendingIntent.getBroadcast(c, 0, tap, flags);
    }

    /** Android sendiri yang bertanya kepada pengguna. false: launchernya tidak bisa. Harus selagi aplikasi ini di depan. */
    static boolean pin(Context c, JSONObject d) {
        AppWidgetManager m = AppWidgetManager.getInstance(c);
        if (!m.isRequestPinAppWidgetSupported()) return false;
        String name = d.optString("nama");
        prefs(c).edit().putString("dipasang", name).putLong("dipasang_kapan", System.currentTimeMillis()).apply();
        Intent done = new Intent(c, Ketuk.class).setAction(PLACED).setData(Uri.parse("voriella:pasang/" + name)).putExtra("nama", name);
        // Launcher menambahkan nomor widgetnya ke surat ini, jadi harus bisa diubah; tujuannya tetap terkunci.
        PendingIntent p = PendingIntent.getBroadcast(c, 0, done, PendingIntent.FLAG_UPDATE_CURRENT | (android.os.Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0));
        Bundle more = null;
        try {
            // Yang ditanyakan Android diperlihatkan rupanya, bukan kisi kosong. Diam: gambarnya ikut dikirim di dalam permintaannya.
            int[] dp = usual(c, d.optString("ukuran"));
            int w = dp[0] * 3 / 2, h = dp[1] * 3 / 2;
            WidgetLukis.Hasil r = WidgetLukis.paint(c, d, live(c, name), w, h, null);
            android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888);
            WidgetLukis.show(new android.graphics.Canvas(b), r, 0, 0, 0);
            RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget_bingkai);
            v.setImageViewBitmap(R.id.gambar, b);
            more = new Bundle();
            more.putParcelable(AppWidgetManager.EXTRA_APPWIDGET_PREVIEW, v);
        } catch (JSONException | RuntimeException e) {
            Log.w("Voriella", "widget: pratinjau", e);
        }
        return m.requestPinAppWidget(new ComponentName(c, KINDS[WidgetRancangan.SIZES.indexOf(d.optString("ukuran"))]), more, p);
    }
}
