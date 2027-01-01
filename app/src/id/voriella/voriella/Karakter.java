package id.voriella.voriella;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.os.SystemClock;
import android.util.Log;
import android.util.LruCache;
import android.view.View;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/** Voriella sendiri, dalam dua wujud dan delapan gerakan (app/karakter, dibuat karakter/siapkan.py). */
final class Karakter extends View {
    static final String HUMAN = "manusia", SPIRIT = "roh";
    static final String IDLE = "idle", WAVE = "melambai", THINK = "berpikir", CODE = "koding", HAPPY = "senang", SAD = "sedih", ANGRY = "marah", SLEEP = "tidur";
    private static final int SIDE = 256, FRAMES = 8, SLEEPY = 60_000;
    /** Bagian bawah gambarnya yang kosong. */
    static final float EMPTY = .08f;

    private static Map<String, int[]> times;
    private static final LruCache<String, Bitmap> SHEETS = new LruCache<>(4);  // ±2 MB tiap lembar

    private final Paint paint = new Paint();
    private final Rect from = new Rect(), to = new Rect();
    private String form = HUMAN, mood = IDLE, once;
    private long since = SystemClock.uptimeMillis(), until;
    private int pokes;

    Karakter(Context c) {
        super(c);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        setOnClickListener(v -> poke());
    }

    /** Wujud yang dipilih pengguna. */
    static String form(Context c) {
        return c.getSharedPreferences("voriella", 0).getString("wujud", HUMAN);
    }

    static void form(Context c, String f) {
        c.getSharedPreferences("voriella", 0).edit().putString("wujud", f).apply();
    }

    void wear(String f) {
        if (f.equals(form)) return;
        form = f;
        invalidate();
    }

    void mood(String m) {
        once = null;
        if (!m.equals(mood)) {
            mood = m;
            since = SystemClock.uptimeMillis();
        }
        pokes = 0;
        invalidate();
    }

    /** Beberapa putaran satu gerakan, lalu diam lagi. */
    void once(String m, int rounds) {
        mood(IDLE);
        since = SystemClock.uptimeMillis();
        if (!ValueAnimator.areAnimatorsEnabled()) return;
        once = m;
        until = since + (long) rounds * length(m);
    }

    private boolean lifted, mirror;
    private float lean;

    /** Miring sekian derajat (negatif ke kiri), dan bila perlu dicerminkan, supaya tangannya selalu ke arah tengah layar. */
    void lean(float degrees, boolean mirrored) {
        lean = degrees;
        mirror = mirrored;
        invalidate();
    }

    boolean still() {
        return !lifted && once == null && mood.equals(IDLE);
    }


    /** Diangkat jari: kedua tangannya ke atas selama itu, lalu turun lagi. */
    void lift(boolean up) {
        mood(IDLE);
        lifted = up;
        since = SystemClock.uptimeMillis();
        if (!up && ValueAnimator.areAnimatorsEnabled()) {
            // Dua bingkai terakhir gerakan itu: tangannya sudah turun.
            int[] t = time(HAPPY);
            once = HAPPY;
            until = since + t[6] + t[7];
            since -= length(HAPPY) - t[6] - t[7];
        }
        invalidate();
    }

    /** Disentuh: bangun, senang, dan lama-lama kesal. */
    private void poke() {
        if (!mood.equals(IDLE)) return;
        int n = pokes + 1;
        boolean slept = once == null && SystemClock.uptimeMillis() - since > SLEEPY;
        once(slept ? WAVE : n % 5 == 0 ? ANGRY : HAPPY, 2);
        pokes = n;
    }

    private int[] time(String m) {
        if (times == null) {
            Map<String, int[]> all = new HashMap<>();
            try (BufferedReader r = new BufferedReader(new InputStreamReader(getContext().getAssets().open("karakter/waktu.txt"), StandardCharsets.UTF_8))) {
                for (String l; (l = r.readLine()) != null; ) {
                    String[] p = l.split(" ");
                    int[] t = new int[FRAMES];
                    for (int i = 0; i < FRAMES; i++) t[i] = Integer.parseInt(p[i + 1]);
                    all.put(p[0], t);
                }
            } catch (IOException e) {
                Log.w("Voriella", "karakter", e);
            }
            times = all;
        }
        int[] t = times.get(form + "_" + m);
        return t == null ? new int[] {200, 200, 200, 200, 200, 200, 200, 200} : t;
    }

    private int length(String m) {
        int all = 0;
        for (int t : time(m)) all += t;
        return all;
    }

    private Bitmap sheet(String m) {
        String name = form + "_" + m;
        Bitmap b = SHEETS.get(name);
        if (b != null) return b;
        BitmapFactory.Options o = new BitmapFactory.Options();
        o.inScaled = false;
        try (InputStream in = getContext().getAssets().open("karakter/" + name + ".png")) {
            b = BitmapFactory.decodeStream(in, null, o);
        } catch (IOException e) {
            Log.w("Voriella", "karakter", e);
        }
        if (b != null) SHEETS.put(name, b);
        return b;
    }

    @Override
    protected void onDraw(Canvas c) {
        long now = SystemClock.uptimeMillis();
        if (once != null && now >= until) {
            once = null;
            since = now;
        }
        boolean moves = ValueAnimator.areAnimatorsEnabled();
        String m = lifted ? HAPPY : once != null ? once : mood.equals(IDLE) && moves && now - since > SLEEPY ? SLEEP : mood;
        Bitmap b = sheet(m);
        if (b == null) return;
        int[] t = time(m);
        int frame = 0;
        long at = moves ? (now - since) % length(m) : 0;
        if (lifted) {
            // Hanya bingkai 3 sampai 6: tangannya terangkat.
            frame = 2;
            at = moves ? (now - since) % (t[2] + t[3] + t[4] + t[5]) : 0;
            while (frame < 5 && at >= t[frame]) at -= t[frame++];
        } else while (frame < FRAMES - 1 && at >= t[frame]) at -= t[frame++];
        int side = Math.min(getWidth(), getHeight()), whole = side / SIDE;
        // Kotak pikselnya tetap tajam bila diperbesar dengan bilangan bulat.
        if (whole > 0) side = whole * SIDE;
        paint.setFilterBitmap(whole == 0);
        from.set(frame * SIDE, 0, (frame + 1) * SIDE, SIDE);
        int x = (getWidth() - side) / 2, y = getHeight() - side;
        to.set(x, y, x + side, y + side);
        if (lean == 0 && !mirror) c.drawBitmap(b, from, to, paint);
        else {
            c.save();
            // Digeser supaya yang miring tetap di dalam kotaknya, dan yang kosong di depannya sedikit.
            c.translate(side * .109f * lean / Kawan.LEAN, -side * .055f * Math.abs(lean) / Kawan.LEAN);
            c.rotate(lean, getWidth() / 2f, getHeight() / 2f);
            if (mirror) c.scale(-1, 1, getWidth() / 2f, getHeight() / 2f);
            paint.setFilterBitmap(true);
            c.drawBitmap(b, from, to, paint);
            c.restore();
        }
        if (moves) postInvalidateDelayed(Math.max(16, t[frame] - at));
    }
}
