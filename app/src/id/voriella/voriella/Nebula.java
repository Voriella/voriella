package id.voriella.voriella;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.os.SystemClock;
import android.view.View;

/**
 * Cahaya ungu di sekeliling layar selagi Voriella dipanggil di atas aplikasi lain. Menyala selagi ia mendengar (membesar mengikuti suara) dan
 * bekerja (lebih cepat), lalu padam dan berhenti menggambar. Juga peredup aplikasi di belakangnya dan kaca di belakang jawabannya.
 */
final class Nebula extends View {
    private static final int[] CLOUDS = {0xFF7A4DFF, 0xFFC45CF0, 0xFF4B5BE8, 0xFFE07BE0, 0xFF6A35C9, 0xFFFFC98A};
    private static final int[] RIM = {0xFF7C55FF, 0xFFD070F5, 0xFF9A5CFF, 0xFF5668FF, 0xFF8A4DF5, 0xFFE58CF5, 0xFF7C55FF};
    private static final int GLASS = 0xF2171228, DIM = 0x590C0716, HELLO = 2600, WASH = 1700;

    private final HomeLook look;
    private final View panel;
    private final Paint cloud = new Paint(Paint.DITHER_FLAG), glass = new Paint(Paint.ANTI_ALIAS_FLAG), rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Shader[] clouds = new Shader[CLOUDS.length];
    private final Shader ring = new SweepGradient(0, 0, RIM, null);
    private final Matrix m = new Matrix();
    private final RectF r = new RectF(), edge = new RectF();
    private float level, loud, speed = 1, turn, shine, sheet;
    private boolean busy, hears, talks;
    private long last, born;

    Nebula(Context c, HomeLook look, View panel) {
        super(c);
        this.look = look;
        this.panel = panel;
        for (int i = 0; i < CLOUDS.length; i++) clouds[i] = new RadialGradient(0, 0, 1, new int[] {CLOUDS[i], CLOUDS[i] & 0xFFFFFF | 0x66000000, CLOUDS[i] & 0xFFFFFF}, new float[] {0, .5f, 1}, Shader.TileMode.CLAMP);
        rim.setStyle(Paint.Style.STROKE);
        rim.setShader(ring);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        // Jawabannya bertambah: kacanya ikut.
        panel.addOnLayoutChangeListener((v, l, t, rr, b, ol, ot, or, ob) -> invalidate());
    }

    /** Dipanggil: menyala sebentar walau belum ada suara. */
    void hello() {
        born = SystemClock.uptimeMillis();
        invalidate();
    }

    void hears(boolean yes) {
        hears = yes;
        if (!yes) loud = 0;
        invalidate();
    }

    /** Selagi mendengar: 0 sampai 1. */
    void loud(float l) {
        loud = l;
    }

    /** Selagi berpikir dan bekerja. */
    void busy(boolean yes) {
        busy = yes;
        invalidate();
    }

    /** Ada percakapan: isinya di atas kaca. Tanpa itu hanya kotak tulisnya yang melayang. */
    void talks(boolean yes) {
        talks = yes;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        boolean moves = ValueAnimator.areAnimatorsEnabled();
        long now = SystemClock.uptimeMillis();
        float dt = last == 0 || now - last > 200 ? .016f : (now - last) / 1000f;
        last = now;
        boolean on = busy || hears || now - born < HELLO;
        shine += ((on ? 1 : 0) - shine) * (moves ? Math.min(1, dt * (on ? 5 : 1.8f)) : 1);
        sheet += ((talks ? 1 : 0) - sheet) * (moves ? Math.min(1, dt * 9) : 1);
        speed += ((busy ? 2.6f : 1) - speed) * Math.min(1, dt * 3);
        level += (loud - level) * Math.min(1, dt * 9);
        if (moves) turn += dt * speed;

        c.drawColor(DIM);
        if (moves && now - born < WASH) wash(c, getWidth(), getHeight(), (now - born) / (float) WASH);
        if (shine > .01f) glow(c, getWidth(), getHeight());
        if (sheet > .01f && panel.getHeight() > 0) {
            r.set(panel.getLeft(), panel.getTop() + panel.getTranslationY(), panel.getRight(), panel.getBottom() + panel.getTranslationY());
            glass.setStyle(Paint.Style.FILL);
            glass.setColor(GLASS);
            glass.setAlpha((int) ((GLASS >>> 24) * sheet));
            c.drawRoundRect(r, look.dp(32), look.dp(32), glass);
            glass.setStyle(Paint.Style.STROKE);
            glass.setStrokeWidth(look.dp(1));
            glass.setColor(0xFFC6AAFA);
            glass.setAlpha((int) (52 * sheet));
            c.drawRoundRect(r, look.dp(32), look.dp(32), glass);
        }
        boolean rests = !on && shine < .01f && Math.abs(sheet - (talks ? 1 : 0)) < .01f;
        if (rests) shine = 0;
        else if (moves || on) postInvalidateDelayed(16);
    }

    /** Baru dipanggil: warnanya membasuh seluruh layar dari sudut-sudutnya, lalu menyusut ke tepi. at: 0 sampai 1. */
    private void wash(Canvas c, int w, int h, float at) {
        float in = Math.min(1, at / .22f), out = Math.max(0, (at - .5f) / .5f);
        in = 1 - (1 - in) * (1 - in);
        out = out * out * (3 - 2 * out);
        for (int i = 0; i < 5; i++) {
            // Empat sudut, dan satu di tengah bawah, tempat ia berada.
            float x = i == 4 ? w * .5f : i % 2 == 0 ? 0 : w, y = i == 4 ? h : i < 2 ? h * .04f : h * .82f;
            x += w * .1f * (float) Math.sin(turn * 1.6 + i * 1.9);
            float size = h * (i == 4 ? .4f : .56f) * (.55f + .45f * in) * (1 - .5f * out);
            m.setScale(size, size);
            m.postTranslate(x, y);
            clouds[i].setLocalMatrix(m);
            cloud.setShader(clouds[i]);
            cloud.setAlpha((int) (150 * in * (1 - out)));
            c.drawCircle(x, y, size, cloud);
        }
    }

    private void glow(Canvas c, int w, int h) {
        float swell = 1 + .55f * level;
        // Gumpalan yang mengitari tepi, pusatnya sedikit di luar layar. Lebih banyak di bawah, tempat ia berada.
        for (int i = 0; i < clouds.length; i++) {
            float x, y, size = look.dp(150 + 26 * (i % 3)) * swell * (1 + .1f * (float) Math.sin(turn * 1.3 + i));
            if (i < 3) {
                x = w * (.5f + .56f * (float) Math.sin(turn * (.42 + .11 * i) + i * 2.1));
                y = h + size * .34f;
            } else {
                double p = (turn * .035 * (i % 2 == 0 ? 1 : -1) + i * .37) % 1;
                float at = (float) (p < 0 ? p + 1 : p) * 2 * (w + h);
                float out = size * .5f;
                if (at < w) {
                    x = at;
                    y = -out;
                } else if (at < w + h) {
                    x = w + out;
                    y = at - w;
                } else if (at < 2 * w + h) {
                    x = w - (at - w - h);
                    y = h + out;
                } else {
                    x = -out;
                    y = h - (at - 2 * w - h);
                }
            }
            m.setScale(size, size);
            m.postTranslate(x, y);
            clouds[i].setLocalMatrix(m);
            cloud.setShader(clouds[i]);
            cloud.setAlpha((int) (shine * Math.min(235, (i == 5 ? 90 : 165) + 60 * level)));
            c.drawCircle(x, y, size, cloud);
        }
        // Pendar di tepi: banyak goresan yang makin sempit, supaya halus.
        edge.set(0, 0, w, h);
        m.setScale(1, h / (float) Math.max(1, w));
        m.preRotate(turn * 24 % 360);
        m.postTranslate(w / 2f, h / 2f);
        ring.setLocalMatrix(m);
        int n = 16;
        for (int i = 0; i < n; i++) {
            float f = 1 - i / (float) n;
            rim.setStrokeWidth(look.dp(58) * f * f * swell + look.dp(3));
            rim.setAlpha((int) (shine * (11 + i * 1.6f)));
            c.drawRoundRect(edge, look.dp(36), look.dp(36), rim);
        }
    }
}
