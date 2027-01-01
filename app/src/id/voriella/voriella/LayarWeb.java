package id.voriella.voriella;

import android.annotation.SuppressLint;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.webkit.JavascriptInterface;
import android.webkit.WebResourceRequest;
import android.webkit.WebResourceResponse;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.TimeUnit;

/**
 * Penggambar layar buatan Voriella, tanpa jaringan, dan tanpa berkas selain yang dipilih pengguna sendiri. Dua bentuk: komponen (layar.html, sumbernya di layar/), yang hanya
 * diberi data; dan halaman yang ditulisnya sendiri (halaman.html), yang skripnya memang berjalan. Karena itu yang datang dari sini selalu
 * dianggap permintaan, bukan perintah: hanya beberapa jenis yang dikenal, dan yang membuka percakapan harus sesudah sentuhan. Dibuat dan
 * dipakai di thread utama.
 */
@SuppressLint("ViewConstructor")
final class LayarWeb extends WebView {
    interface Dengar {
        void said(JSONObject what);
    }

    /** Membuka pemilih berkas HP. Hasilnya wajib dijawab, juga bila batal (null): tanpa itu tombolnya mati sampai layarnya dibuka lagi. */
    interface Pilih {
        void files(android.webkit.ValueCallback<android.net.Uri[]> back, String[] types, boolean many);
    }

    Pilih pick;  // kosong saat diperiksa
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private final Dengar ear;
    private boolean ready, gone;
    private String waiting;
    private final String free;  // kerangka halaman yang ditulisnya sendiri
    private long touch;

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(android.view.MotionEvent e) {
        touch = android.os.SystemClock.uptimeMillis();
        return super.onTouchEvent(e);
    }

    /** Baru saja disentuh orang. Pembaca layar mengetuk tanpa sentuhan. */
    boolean touched() {
        return android.os.SystemClock.uptimeMillis() - touch < 2000 || getContext().getSystemService(android.view.accessibility.AccessibilityManager.class).isTouchExplorationEnabled();
    }

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    LayarWeb(Context c, Dengar ear) throws IOException {
        super(c);
        this.ear = ear;
        WebSettings s = getSettings();
        s.setJavaScriptEnabled(true);
        s.setBlockNetworkLoads(true);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        s.setSaveFormData(false);
        s.setTextZoom(Math.round(100 * c.getResources().getConfiguration().fontScale));
        setWebViewClient(new WebViewClient() {
            @Override
            public boolean shouldOverrideUrlLoading(WebView v, WebResourceRequest r) {
                if (r.hasGesture() && ("https".equals(r.getUrl().getScheme()) || "http".equals(r.getUrl().getScheme()))) try {
                    tell(new JSONObject().put("t", "tautan").put("ke", r.getUrl().toString()));
                } catch (JSONException ignored) {
                }
                return true;
            }

            @Override
            public WebResourceResponse shouldInterceptRequest(WebView v, WebResourceRequest r) {
                String to = r.getUrl().getScheme();
                return "data".equals(to) || "about".equals(to) ? null : new WebResourceResponse("text/plain", "utf-8", 403, "Tidak", null, new ByteArrayInputStream(new byte[0]));
            }

            @Override
            public boolean onRenderProcessGone(WebView v, android.webkit.RenderProcessGoneDetail d) {
                try {
                    tell(new JSONObject().put("t", "mati"));
                } catch (JSONException ignored) {
                }
                return true;  // tanpa ini Android menutup seluruh aplikasi
            }
        });
        addJavascriptInterface(new Object() {
            @JavascriptInterface
            public void kirim(String s) {
                if (s.length() > 1 << 20) return;
                try {
                    JSONObject o = new JSONObject(s);
                    MAIN.post(() -> tell(o));
                } catch (JSONException ignored) {
                }
            }
        }, "Aplikasi");
        setWebChromeClient(new android.webkit.WebChromeClient() {
            @Override
            public boolean onShowFileChooser(WebView v, android.webkit.ValueCallback<android.net.Uri[]> back, FileChooserParams p) {
                if (gone || pick == null || !touched()) back.onReceiveValue(null);
                else pick.files(back, p.getAcceptTypes(), p.getMode() == FileChooserParams.MODE_OPEN_MULTIPLE);
                return true;
            }

            // Tanpa kotak alert, confirm, dan prompt: bisa menyerupai pertanyaan sistem.
            @Override
            public boolean onJsAlert(WebView v, String u, String m, android.webkit.JsResult r) {
                r.cancel();
                return true;
            }

            @Override
            public boolean onJsConfirm(WebView v, String u, String m, android.webkit.JsResult r) {
                r.cancel();
                return true;
            }

            @Override
            public boolean onJsPrompt(WebView v, String u, String m, String d, android.webkit.JsPromptResult r) {
                r.cancel();
                return true;
            }
        });
        String parts = asset(c, "layar.html");
        // Kedua hurufnya sudah ada di sana.
        int from = parts.indexOf("@font-face"), to = parts.indexOf("}", parts.indexOf("font-family:Ikon"));
        free = asset(c, "halaman.html").replace("@HURUF@", parts.substring(from, to + 1));
        whole = parts;
    }

    private final String whole;
    private Boolean own;  // yang sedang dimuat: halaman tulisannya sendiri, atau komponen

    static String asset(Context c, String name) throws IOException {
        try (InputStream in = c.getAssets().open("layar/" + name)) {
            ByteArrayOutputStream all = new ByteArrayOutputStream();
            byte[] b = new byte[65536];
            for (int n; (n = in.read(b)) > 0; ) all.write(b, 0, n);
            return all.toString("UTF-8");
        }
    }

    private void tell(JSONObject o) {
        if (gone) return;
        if (o.optString("t").equals("siap")) {
            ready = true;
            if (waiting != null) run(waiting);
            waiting = null;
        } else ear.said(o);
    }

    private void run(String js) {
        if (!gone) evaluateJavascript(js, null);
    }

    /** Warna tepi atasnya, atau 0. */
    static int color(JSONObject page) {
        String s = page.optString("warna");
        return s.matches("#[0-9A-Fa-f]{6}") ? android.graphics.Color.parseColor(s) : 0;
    }

    void open(JSONObject page, boolean check) throws JSONException {
        if (page.has("halaman")) {
            own = true;
            ready = false;
            waiting = null;
            int k = color(page);
            setBackgroundColor(k == 0 ? 0xFF201C2D : k);
            String given = safe(new JSONObject().put("data", page.opt("data") == null ? new JSONObject() : page.opt("data")).put("bahasa", Kata.code()).put("periksa", check)).replace("<", "\\u003c");
            loadDataWithBaseURL(null, free.replace("@BAHASA@", Kata.code()).replace("@WARNA@", k == 0 ? "#201c2d" : page.optString("warna")).replace("@ISI@", given).replace("@HALAMAN@", page.getString("halaman")), "text/html", "utf-8", null);
            return;
        }
        if (own == null || own) {
            own = false;
            ready = false;
            setBackgroundColor(0xFF201C2D);
            loadDataWithBaseURL(null, whole, "text/html", "utf-8", null);
        }
        JSONObject p = new JSONObject();
        for (String k : new String[] {"komponen", "data", "segar"}) p.put(k, page.opt(k));
        String js = "layar.buka(" + safe(p.put("periksa", check)) + ")";
        if (ready) run(js);
        else waiting = js;
    }

    /** JSON di dalam skrip: dua pemisah baris ini sah di JSON, tetapi tidak di JavaScript yang lama. */
    private static String safe(JSONObject o) {
        return o.toString().replace("\u2028", "\\u2028").replace("\u2029", "\\u2029");
    }

    void answer(int id, JSONObject what) {
        run("layar.hasil(" + id + "," + safe(what) + ")");
    }

    void save() {
        if (ready) run("layar.simpan()");
    }

    void close() {
        gone = true;
        if (getParent() != null) ((android.view.ViewGroup) getParent()).removeView(this);
        destroy();
    }

    /** Digambar sekali di layar yang tidak terlihat. Hasilnya {galat: [...], teks, catatan}, dan gambarnya di picture[0]. Bukan dari thread utama. */
    static JSONObject check(Context c, JSONObject page, byte[][] picture) throws IOException, InterruptedException {
        SynchronousQueue<JSONObject> q = new SynchronousQueue<>();
        LayarWeb[] w = new LayarWeb[1];
        LayarPotret[] p = new LayarPotret[1];
        boolean own = page.has("halaman");
        Dengar done = o -> new Thread(() -> {
            try {
                String t = o.optString("t");
                if (t.equals("diperiksa") || t.equals("mati")) q.offer(o, 5, TimeUnit.SECONDS);
                else if (own && t.equals("panggil")) {
                    // Isinya yang sebenarnya, supaya yang diperiksa dan dipotret sama dengan yang nanti dilihat pengguna.
                    JSONObject r = new JSONObject();
                    try {
                        r.put("nilai", o.optString("apa").equals("alat") ? tool(c, o.optString("alat"), o.opt("masukan")) : phone(c));
                    } catch (Exception e) {
                        r.put("galat", e.getMessage() == null ? e.toString() : e.getMessage());
                    }
                    MAIN.post(() -> {
                        if (w[0] != null) w[0].answer(o.optInt("id"), r);
                    });
                }
            } catch (InterruptedException | JSONException ignored) {
            }
        }, "layar-periksa").start();
        MAIN.post(() -> {
            try {
                w[0] = new LayarWeb(c.getApplicationContext(), done);
                try {
                    p[0] = new LayarPotret(c.getApplicationContext(), w[0]);
                } catch (RuntimeException e) {
                    android.util.Log.w("Voriella", "voriella: potret", e);
                    w[0].layout(0, 0, 1080, 2000);
                }
                w[0].open(page, true);
            } catch (Exception e) {  // juga bila WebView sedang diperbarui atau dimatikan
                try {
                    done.said(new JSONObject().put("t", "mati").put("kenapa", e.toString()));
                } catch (JSONException ignored) {
                }
            }
        });
        try {
            JSONObject o = q.poll(own ? 40 : 25, TimeUnit.SECONDS);
            if (o == null) throw new IOException("Layarnya tidak selesai digambar" + (own ? " dalam 40 detik. Mungkin skripnya berputar tanpa henti." : " dalam 25 detik."));
            if (o.optString("t").equals("mati")) throw new IOException("Penggambar layar di HP ini tidak menyala, atau halamannya terlalu berat. " + o.optString("kenapa"));
            if (p[0] != null && picture != null) picture[0] = shoot(p[0], w[0], o);
            return o;
        } finally {
            MAIN.post(() -> {
                if (p[0] != null) p[0].close();
                if (w[0] != null) w[0].close();
                w[0] = null;
            });
        }
    }

    /** Atasnya, sesaat kemudian (supaya geraknya terlihat), dan bawahnya bila panjang. */
    private static byte[] shoot(LayarPotret p, LayarWeb w, JSONObject o) throws InterruptedException {
        java.util.List<android.graphics.Bitmap> all = new java.util.ArrayList<>();
        Thread.sleep(o.has("layar") ? 100 : 500);
        all.add(p.take());
        boolean tall = o.optInt("tinggi") > o.optInt("layar") * 1.15;
        if (tall) MAIN.post(() -> w.run("scrollTo(0, 1e6)"));
        Thread.sleep(700);
        if (o.has("layar")) all.add(p.take());
        return LayarPotret.sheet(all);
    }

    /** Untuk bacaHp. */
    static JSONObject phone(Context c) throws JSONException {
        android.os.BatteryManager b = c.getSystemService(android.os.BatteryManager.class);
        android.app.ActivityManager.MemoryInfo m = new android.app.ActivityManager.MemoryInfo();
        c.getSystemService(android.app.ActivityManager.class).getMemoryInfo(m);
        java.io.File f = c.getFilesDir();
        return new JSONObject().put("baterai", b.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY)).put("mengisi", b.isCharging())
                .put("simpanan_sisa", f.getUsableSpace()).put("simpanan_total", f.getTotalSpace()).put("memori_sisa", m.availMem).put("memori_total", m.totalMem);
    }

    /** Untuk jalankanAlat: program Voriella di ruangnya sendiri. */
    static Object tool(Context c, String name, Object given) throws Exception {
        if (!name.matches("[A-Za-z0-9][A-Za-z0-9_.-]{0,63}")) throw new IOException(Kata.t("Nama alatnya salah."));
        AsistenDiri self = AsistenDiri.get(c);
        if (!self.installed()) throw new IOException(Kata.f("Ruang {0} belum disiapkan.", AsistenAgen.NAME));
        String in = JSONObject.wrap(given) instanceof String ? JSONObject.quote((String) given) : String.valueOf(JSONObject.wrap(given));
        if (in.length() > 60000) throw new IOException(Kata.t("Datanya terlalu besar untuk alat itu."));
        LinuxRun r = self.run(AsistenDiri.HOME + "/alat/" + name + " 2>/tmp/layar-galat || { k=$?; tail -c 300 /tmp/layar-galat; exit $k; }", 60, "MASUKAN=" + in);
        String out = r.out.trim();
        if (r.code != 0) throw new IOException(Kata.f("Alat {0} gagal. {1}", name, out.substring(Math.max(0, out.length() - 300))));
        try {
            return out.startsWith("{") ? new JSONObject(out) : out.startsWith("[") ? new JSONArray(out) : new JSONObject().put("teks", out);
        } catch (JSONException e) {
            return new JSONObject().put("teks", out);
        }
    }
}
