package id.voriella.voriella;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.BitmapShader;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.Base64;
import android.util.LruCache;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** Menggambar rancangan widget menjadi gambar: bagian diam di bawah dan di atas, dan bingkai-bingkai bagian yang bergerak di antaranya. */
final class WidgetLukis {
    /** Android menolak widget yang gambarnya lebih dari 1,5 layar; ini jauh di bawahnya. */
    private static final int MOVING = 7 << 20, MOST = 40, LEAST = 10;

    static final class Lapis {
        Bitmap picture;
        /** Tempatnya di widget, dalam piksel. */
        final Rect at = new Rect();
    }

    static final class Hasil {
        Lapis below, above;
        final List<Bitmap> frames = new ArrayList<>();
        final Rect moving = new Rect();
        /** Milidetik tiap bingkai. */
        int each;
        List<WidgetRancangan.Titik> taps = new ArrayList<>();
        /** Kanvas ke piksel widget. */
        float scale, left, top;
        String words = "", mark;
        final Set<String> notes = new LinkedHashSet<>();
    }

    private static final LruCache<Integer, Typeface> FACES = new LruCache<>(12);
    private static final LruCache<String, Bitmap> PICTURES = new LruCache<String, Bitmap>(12 << 20) {
        @Override
        protected int sizeOf(String k, Bitmap b) {
            return b.getByteCount();
        }
    };

    private final Context c;
    private final Set<String> notes, words = new LinkedHashSet<>();

    private WidgetLukis(Context c, Set<String> notes) {
        this.c = c;
        this.notes = notes;
    }

    // ---- Satu widget ----

    /** had: Hasil.mark yang terakhir ditampilkan; bila tidak ada yang berubah, hasilnya null. */
    static Hasil paint(Context c, JSONObject design, JSONObject live, int w, int h, String had) throws JSONException {
        Hasil r = new Hasil();
        Rumus.Isi i = WidgetRancangan.env(design, live, LayarWeb.phone(c), System.currentTimeMillis());
        int[] m = WidgetRancangan.moving(design);
        int all = design.getJSONArray("gambar").length();
        double loop = design.optDouble("putaran", 3);
        int n = m[0] == m[1] ? 0 : (int) Math.max(2, Math.min(MOST, Math.round(loop * design.optDouble("bingkai", 12))));
        JSONArray below = WidgetRancangan.frame(design, i, 0, m[0], 0, r.taps);
        List<JSONArray> frames = new ArrayList<>();
        StringBuilder mark = new StringBuilder().append(design.optLong("versi")).append(' ').append(w).append('x').append(h).append(below);
        for (int k = 0; k < n; k++) {
            frames.add(WidgetRancangan.frame(design, i, m[0], m[1], k / (double) n, k == 0 ? r.taps : null));
            mark.append(frames.get(k));
        }
        JSONArray above = WidgetRancangan.frame(design, i, m[1], all, 0, r.taps);
        mark.append(above);
        for (WidgetRancangan.Titik t : r.taps) mark.append(t.path).append(t.rows).append(t.mark);
        r.mark = mark.length() + "/" + mark.toString().hashCode();
        if (r.mark.equals(had)) return null;

        JSONArray k = design.getJSONArray("kanvas");
        r.scale = (float) Math.min(w / k.getDouble(0), h / k.getDouble(1));
        r.left = (float) (w - k.getDouble(0) * r.scale) / 2;
        r.top = (float) (h - k.getDouble(1) * r.scale) / 2;
        WidgetLukis p = new WidgetLukis(c, r.notes);
        r.below = p.layer(below, r, w, h);
        r.above = p.layer(above, r, w, h);
        if (n > 0) p.move(frames, r, w, h, loop);
        r.words = String.join(", ", p.words);
        return r;
    }

    private void onto(Canvas to, JSONArray shapes, Hasil r, float s, float dx, float dy) throws JSONException {
        to.scale(s, s);
        to.translate(r.left - dx, r.top - dy);
        to.scale(r.scale, r.scale);
        shapes(to, shapes, 1);
    }

    private Lapis layer(JSONArray shapes, Hasil r, int w, int h) throws JSONException {
        if (shapes.length() == 0) return null;
        Lapis l = new Lapis();
        l.picture = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        l.at.set(0, 0, w, h);
        onto(new Canvas(l.picture), shapes, r, 1, 0, 0);
        return l;
    }

    /** Yang dikirim hanya kotak tempat gerakannya terjadi. Bila masih terlalu besar, dikurangi bingkainya, lalu ketajamannya. */
    private void move(List<JSONArray> frames, Hasil r, int w, int h, double loop) throws JSONException {
        int f = 4, sw = Math.max(1, w / f), sh = Math.max(1, h / f), n = frames.size();
        Bitmap small = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888);
        int[] px = new int[sw * sh];
        int x0 = sw, y0 = sh, x1 = -1, y1 = -1;
        for (JSONArray a : frames) {
            small.eraseColor(0);
            onto(new Canvas(small), a, r, 1f / f, 0, 0);
            small.getPixels(px, 0, sw, 0, 0, sw, sh);
            for (int y = 0, q = 0; y < sh; y++) for (int x = 0; x < sw; x++, q++) if (px[q] >>> 24 != 0) {
                if (x < x0) x0 = x;
                if (x > x1) x1 = x;
                if (y < y0) y0 = y;
                if (y > y1) y1 = y;
            }
        }
        small.recycle();
        if (x1 < 0) return;
        r.moving.set(Math.max(0, (x0 - 1) * f), Math.max(0, (y0 - 1) * f), Math.min(w, (x1 + 2) * f), Math.min(h, (y1 + 2) * f));
        double area = 4.0 * r.moving.width() * r.moving.height();
        int keep = n;
        while (keep > LEAST && Math.sqrt(MOVING / (area * keep)) < .7) keep--;
        float s = (float) Math.min(1, Math.sqrt(MOVING / (area * keep)));
        if (keep < n) notes.add("Bagian yang bergerak luas (" + Math.round(100 * area / (4.0 * w * h)) + "% dari widget), jadi geraknya hanya " + keep + " bingkai dari " + n + ". Kecilkan daerah yang bergerak atau pendekkan putaran agar lebih halus.");
        else if (s < .8f) notes.add("Bagian yang bergerak luas, jadi gambarnya sedikit kurang tajam.");
        for (int k = 0; k < keep; k++) {
            Bitmap b = Bitmap.createBitmap(Math.max(1, Math.round(r.moving.width() * s)), Math.max(1, Math.round(r.moving.height() * s)), Bitmap.Config.ARGB_8888);
            onto(new Canvas(b), frames.get(k * n / keep), r, s, r.moving.left, r.moving.top);
            r.frames.add(b);
        }
        r.each = (int) Math.max(40, Math.round(loop * 1000 / keep));
    }

    /** Seluruh widget pada satu bingkai, untuk dilihat. */
    static void show(Canvas to, Hasil r, int frame, float x, float y) {
        Paint p = new Paint(Paint.FILTER_BITMAP_FLAG);
        if (r.below != null) to.drawBitmap(r.below.picture, x, y, p);
        if (!r.frames.isEmpty()) {
            RectF at = new RectF(r.moving);
            at.offset(x, y);
            to.drawBitmap(r.frames.get(frame % r.frames.size()), null, at, p);
        }
        if (r.above != null) to.drawBitmap(r.above.picture, x, y, p);
    }

    /** Untuk Voriella: widgetnya di atas latar seperti layar utama; yang bergerak diperlihatkan empat saatnya. */
    static byte[] look(Hasil r, int w, int h) {
        boolean moves = !r.frames.isEmpty();
        int gap = 28, cols = moves ? 2 : 1;
        Bitmap b = Bitmap.createBitmap(cols * (w + gap) + gap, cols * (h + gap) + gap, Bitmap.Config.ARGB_8888);
        Canvas to = new Canvas(b);
        Paint p = new Paint();
        p.setShader(new LinearGradient(0, 0, b.getWidth(), b.getHeight(), new int[] {0xFF3A4A63, 0xFF7E8FA6, 0xFFB9A79B}, null, Shader.TileMode.CLAMP));
        to.drawPaint(p);
        for (int k = 0; k < cols * cols; k++) show(to, r, k * r.frames.size() / 4, gap + k % cols * (w + gap), gap + k / cols * (h + gap));
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        b.compress(Bitmap.CompressFormat.JPEG, 86, o);
        b.recycle();
        return o.toByteArray();
    }

    /** Animasi isi daya pada saat t, memenuhi w x h. */
    static void play(Context c, Canvas to, IsiDayaRancangan.Putar p, double t, int w, int h, Set<String> notes) throws JSONException {
        WidgetLukis l = new WidgetLukis(c, notes);
        int saved = to.save();
        to.scale((float) (w / p.w), (float) (h / p.h));
        l.shapes(to, p.ground, 1);
        to.restoreToCount(saved);
        saved = to.save();
        float s = (float) Math.min(w / p.w, h / p.h);
        to.translate((float) (w - p.w * s) / 2, (float) (h - p.h * s) / 2);
        to.scale(s, s);
        l.shapes(to, p.below, 1);
        l.shapes(to, p.at(t), 1);
        l.shapes(to, p.above, 1);
        to.restoreToCount(saved);
    }

    // ---- Bentuk ----

    private void shapes(Canvas to, JSONArray all, float alpha) throws JSONException {
        for (int i = 0; i < all.length(); i++) shape(to, all.getJSONObject(i), alpha);
    }

    private static float f(JSONObject o, String k, double none) {
        return (float) o.optDouble(k, none);
    }

    private void shape(Canvas to, JSONObject o, float alpha) throws JSONException {
        String kind = o.getString("jenis");
        float a = alpha * Math.max(0, Math.min(1, f(o, "buram", 1))), w = f(o, "w", 0), h = f(o, "h", 0), z = f(o, "skala", 1), turn = f(o, "putar", 0);
        if (a <= 0) return;
        int saved = to.save();
        to.translate(f(o, "x", 0), f(o, "y", 0));
        if (z != 1 || turn != 0) {
            boolean box = kind.equals("kotak") || kind.equals("gambar");
            JSONArray p = o.optJSONArray("poros");
            float px = p != null ? (float) p.getDouble(0) : box ? w / 2 : 0, py = p != null ? (float) p.getDouble(1) : box ? h / 2 : 0;
            to.rotate(turn, px, py);
            to.scale(z, z, px, py);
        }
        switch (kind) {
            case "grup":
                if (a < 1) to.saveLayerAlpha(null, Math.round(a * 255));
                shapes(to, o.getJSONArray("anak"), 1);
                break;
            case "kotak": {
                RectF r = new RectF(0, 0, w, h);
                float round = Math.min(f(o, "sudut", 0), Math.min(w, h) / 2);
                Path p = new Path();
                p.addRoundRect(r, round, round, Path.Direction.CW);
                path(to, o, p, r, a);
                break;
            }
            case "lingkaran": {
                float r = f(o, "r", 0);
                Path p = new Path();
                p.addCircle(0, 0, r, Path.Direction.CW);
                path(to, o, p, new RectF(-r, -r, r, r), a);
                break;
            }
            case "busur": {
                float r = f(o, "r", 0), sweep = Math.max(-360, Math.min(360, f(o, "sapu", 0)));
                if (sweep == 0) break;
                RectF at = new RectF(-r, -r, r, r);
                Paint p = brush(o, "garis", at, a);
                line(p, o);
                if (o.optBoolean("datar")) p.setStrokeCap(Paint.Cap.BUTT);
                to.drawArc(at, f(o, "dari", 0) - 90, sweep, false, p);
                break;
            }
            case "jalur": {
                Jalur j = new Jalur(o.getString("d"));
                Path p = new Path();
                for (float[] s : j.steps) {
                    if (s[0] == 0) p.moveTo(s[1], s[2]);
                    else if (s[0] == 1) p.lineTo(s[1], s[2]);
                    else if (s[0] == 2) p.cubicTo(s[1], s[2], s[3], s[4], s[5], s[6]);
                    else p.close();
                }
                path(to, o, p, new RectF(j.left, j.top, j.right, j.bottom), a);
                break;
            }
            case "ikon": {
                float u = f(o, "ukuran", 24);
                Paint p = brush(o, "isi", new RectF(0, 0, u, u), a);
                p.setTypeface(face(-1));
                p.setTextSize(u);
                to.drawText(o.getString("ikon"), 0, u, p);
                break;
            }
            case "teks":
                text(to, o, a);
                break;
            default:
                picture(to, o, w, h, a);
        }
        to.restoreToCount(saved);
    }

    private static void line(Paint p, JSONObject o) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(f(o, "tebal", 1));
        p.setStrokeCap(Paint.Cap.ROUND);
        p.setStrokeJoin(Paint.Join.ROUND);
    }

    private static void path(Canvas to, JSONObject o, Path p, RectF at, float a) throws JSONException {
        if (o.has("isi") || !o.has("garis")) to.drawPath(p, brush(o, "isi", at, a));
        if (o.has("garis")) {
            Paint l = brush(o, "garis", at, a);
            line(l, o);
            if (o.has("isi")) l.clearShadowLayer();
            to.drawPath(p, l);
        }
    }

    private static int[] colors(JSONArray l) throws JSONException {
        int[] c = new int[l.length()];
        for (int i = 0; i < c.length; i++) c[i] = Rumus.color(l.getString(i));
        return c;
    }

    private static Paint brush(JSONObject o, String which, RectF at, float a) throws JSONException {
        Paint p = new TextPaint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG | Paint.DITHER_FLAG);
        Object v = o.opt(which);
        if (v instanceof JSONObject) {
            JSONObject g = (JSONObject) v;
            float x = at.centerX(), y = at.centerY(), w = Math.max(.01f, at.width()), h = Math.max(.01f, at.height());
            if (g.has("gradasi")) {
                double d = Math.toRadians(g.optDouble("arah", 180)), sin = Math.sin(d), cos = Math.cos(d), len = (Math.abs(w * sin) + Math.abs(h * cos)) / 2;
                p.setShader(new LinearGradient((float) (x - sin * len), (float) (y + cos * len), (float) (x + sin * len), (float) (y - cos * len), colors(g.getJSONArray("gradasi")), null, Shader.TileMode.CLAMP));
            } else p.setShader(new RadialGradient(x, y, Math.max(w, h) / 2, colors(g.getJSONArray("pancar")), null, Shader.TileMode.CLAMP));
        } else p.setColor(v == null ? Color.WHITE : Rumus.color((String) v));
        p.setAlpha(Math.round(p.getAlpha() * a));
        JSONObject b = o.optJSONObject("bayang");
        if (b != null) p.setShadowLayer(Math.max(.1f, Math.min(60, f(b, "kabur", 8))), f(b, "x", 0), f(b, "y", 0), Rumus.color(b.getString("warna")));
        if (f(o, "kabur", 0) > 0) p.setMaskFilter(new BlurMaskFilter(Math.min(60, f(o, "kabur", 0)), BlurMaskFilter.Blur.NORMAL));
        return p;
    }

    /** weight: 300 sampai 900; -1 huruf ikon. */
    private Typeface face(int weight) {
        synchronized (FACES) {
            Typeface t = FACES.get(weight);
            if (t == null) {
                try {
                    t = weight < 0 ? Typeface.createFromAsset(c.getAssets(), "Ikon.ttf")
                            : new Typeface.Builder(c.getAssets(), "Figtree.ttf").setFontVariationSettings("'wght' " + weight).setWeight(weight).build();
                } catch (RuntimeException ignored) {
                    // pakai huruf HP
                }
                if (t == null) t = Typeface.DEFAULT;
                FACES.put(weight, t);
            }
            return t;
        }
    }

    private void text(Canvas to, JSONObject o, float a) throws JSONException {
        String s = o.getString("teks"), side = o.optString("rata", "kiri"), kind = o.optString("huruf", "biasa");
        if (s.isEmpty()) return;
        float u = f(o, "ukuran", 14), wide = f(o, "lebar", 0);
        int weight = Math.round(Math.max(300, Math.min(900, f(o, "tebal", 500))) / 50) * 50, lines = (int) Math.max(1, Math.min(20, f(o, "baris", 1)));
        if (u <= 0) return;
        words.add(s);
        TextPaint p = (TextPaint) brush(o, "isi", new RectF(0, 0, wide > 0 ? wide : u * s.length() * .55f, u * 1.25f * lines), a);
        p.setTypeface(kind.equals("biasa") ? face(weight) : Typeface.create(kind.equals("mono") ? "monospace" : kind.equals("tulis") ? "cursive" : "serif", weight >= 600 ? Typeface.BOLD : Typeface.NORMAL));
        p.setTextSize(u);
        p.setLetterSpacing(f(o, "jarak", 0) / u);
        if (wide <= 0 || lines == 1) {
            float has = p.measureText(s);
            if (wide > 0 && has > wide) {
                float least = u * .65f, fit = u * wide / has;
                p.setTextSize(Math.max(least, fit));
                if (fit < least) {
                    notes.add("Tulisan “" + s + "” terpotong: tidak muat di lebar " + Math.round(wide) + ".");
                    s = TextUtils.ellipsize(s, p, wide, TextUtils.TruncateAt.END).toString();
                } else if (fit < u * .85f) notes.add("Tulisan “" + s + "” dikecilkan menjadi " + Math.round(fit) + " supaya muat.");
                has = p.measureText(s);
            }
            float x = side.equals("tengah") ? (wide - has) / 2 : side.equals("kanan") ? wide - has : 0;
            to.drawText(s, x, -p.ascent(), p);
            return;
        }
        StaticLayout l = StaticLayout.Builder.obtain(s, 0, s.length(), p, Math.max(1, Math.round(wide))).setIncludePad(false).setMaxLines(lines).setEllipsize(TextUtils.TruncateAt.END)
                .setAlignment(side.equals("tengah") ? Layout.Alignment.ALIGN_CENTER : side.equals("kanan") ? Layout.Alignment.ALIGN_OPPOSITE : Layout.Alignment.ALIGN_NORMAL).build();
        if (l.getLineCount() > 0 && l.getEllipsisCount(l.getLineCount() - 1) > 0) notes.add("Tulisan “" + (s.length() > 40 ? s.substring(0, 40) + "…" : s) + "” terpotong di baris ke-" + lines + ".");
        l.draw(to);
    }

    private void picture(Canvas to, JSONObject o, float w, float h, float a) throws JSONException {
        if (w <= 0 || h <= 0) return;
        String s = o.optString("sumber");
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        Bitmap b = s.isEmpty() ? null : read(s);
        if (b == null) {
            p.setColor(0x1FFFFFFF);
            notes.add(s.isEmpty() ? "Gambar belum ada isinya." : "Gambar tidak bisa dibaca: harus PNG, JPEG, atau WebP dalam base64.");
        } else {
            float z = Math.max(w / b.getWidth(), h / b.getHeight());
            Matrix m = new Matrix();
            m.setScale(z, z);
            m.postTranslate((w - b.getWidth() * z) / 2, (h - b.getHeight() * z) / 2);
            BitmapShader sh = new BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
            sh.setLocalMatrix(m);
            p.setShader(sh);
            p.setAlpha(Math.round(255 * a));
        }
        float r = Math.min(f(o, "sudut", 0), Math.min(w, h) / 2);
        to.drawRoundRect(0, 0, w, h, r, r, p);
    }

    private static Bitmap read(String s) {
        String key = s.length() + "/" + s.hashCode();
        synchronized (PICTURES) {
            Bitmap b = PICTURES.get(key);
            if (b != null) return b;
            try {
                byte[] d = Base64.decode(s.startsWith("data:") ? s.substring(s.indexOf(',') + 1) : s, Base64.DEFAULT);
                BitmapFactory.Options o = new BitmapFactory.Options();
                o.inJustDecodeBounds = true;
                BitmapFactory.decodeByteArray(d, 0, d.length, o);
                if (o.outWidth <= 0 || o.outHeight <= 0) return null;
                o.inSampleSize = 1;
                while ((long) o.outWidth / o.inSampleSize * (o.outHeight / o.inSampleSize) > 1_600_000L) o.inSampleSize *= 2;
                o.inJustDecodeBounds = false;
                b = BitmapFactory.decodeByteArray(d, 0, d.length, o);
                if (b != null) PICTURES.put(key, b);
                return b;
            } catch (IllegalArgumentException e) {
                return null;
            }
        }
    }
}
