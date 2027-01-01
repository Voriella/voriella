package id.voriella.voriella;

import android.animation.ValueAnimator;
import android.graphics.Bitmap;
import android.graphics.BlurMaskFilter;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Shader;
import android.graphics.SweepGradient;
import android.os.SystemClock;
import android.view.View;

/**
 * Lambang Voriella: lingkaran hampa dengan cahaya di tepinya, yang menunjukkan keadaannya. Yang besar ada di belakang karakternya, dengan
 * satu bintang untuk tiap hal yang diingatnya.
 */
final class Cahaya extends View {
    static final int CALM = 0, WORK = 1, ASK = 2, DONE = 3, WRONG = 4, BORN = 5;
    private static final int STEPS = 48, RING = 124;

    private final HomeLook look;
    private final boolean big;
    private final Paint ring = new Paint(Paint.ANTI_ALIAS_FLAG), fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private int state, stars;
    private long since;
    private Bitmap glow;
    private Shader rim;

    Cahaya(HomeLook look, boolean big) {
        super(look.c);
        this.look = look;
        this.big = big;
        ring.setStyle(Paint.Style.STROKE);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }

    void state(int s) {
        if (s == state && since > 0) return;
        state = s;
        since = SystemClock.uptimeMillis();
        glow = null;
        invalidate();
    }

    void stars(int n) {
        stars = Math.min(n, 160);
        invalidate();
    }

    private static float some(int n) {
        double x = Math.sin(n * 127.1 + 11.7) * 43758.5453;
        return (float) (x - Math.floor(x));
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        glow = null;
    }

    /** Terang di tiap sudut, dihitung dari titik paling terang di sudut nol. */
    private void shade(float x, float y, float r0) {
        float wide = state == WORK ? .95f : state == ASK ? .8f : state == DONE ? 9 : state == WRONG ? .7f : 1.15f, strong = state == WRONG ? .4f : 1;
        int[] g = new int[STEPS + 1], r = new int[STEPS + 1];
        for (int i = 0; i <= STEPS; i++) {
            double d = Math.min(i, STEPS - i) * 2 * Math.PI / STEPS;
            float v = strong * (float) Math.exp(-(d / wide) * (d / wide)), warm = state == WRONG ? 0 : v * v;
            int color = 201 + Math.round(54 * warm) << 16 | 162 + Math.round(62 * warm) << 8 | 255 - Math.round(75 * warm);
            g[i] = Math.round(255 * .8f * v) << 24 | color;
            float low = big ? .2f : .38f;
            r[i] = Math.round(255 * (low + (1 - low) * v)) << 24 | color;
        }
        // Dikaburkan sekali, lalu gambarnya yang diputar: halus dan murah.
        int side = Math.max(1, Math.round(r0 * 3.4f));
        glow = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888);
        Paint soft = new Paint(Paint.ANTI_ALIAS_FLAG);
        soft.setDither(true);
        soft.setStyle(Paint.Style.STROKE);
        soft.setShader(new SweepGradient(side / 2f, side / 2f, g, null));
        soft.setStrokeWidth(r0 * .16f);
        soft.setMaskFilter(new BlurMaskFilter(r0 * .2f, BlurMaskFilter.Blur.NORMAL));
        new Canvas(glow).drawCircle(side / 2f, side / 2f, r0, soft);
        rim = new SweepGradient(x, y, r, null);
    }

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth(), h = getHeight();
        if (w == 0 || h == 0) return;
        float r = big ? look.dp(RING) : w * .4f, x = w / 2f, y = big ? r + look.dp(24) : h / 2f;
        boolean moves = ValueAnimator.areAnimatorsEnabled();
        long now = SystemClock.uptimeMillis();
        float t = moves ? now % 6283000 / 1000f : 1.2f, breath = .5f + .5f * (float) Math.sin(t * 1.1), at = -.9f + .12f * (float) Math.sin(t * .3), strong = .85f + .15f * breath;
        if (state == WORK) {
            at = t * 2.2f;
            strong = 1;
        } else if (state == ASK) at = -(float) Math.PI / 2;
        else if (state == WRONG) at = (float) Math.PI / 2;
        else if (state == BORN) {
            float a = moves ? Math.min(1, (now - since) / 2600f) : 1;
            strong *= 1 - (1 - a) * (1 - a) * (1 - a);
        }
        if (big) {
            for (int i = 0; i < stars; i++) {
                float a = i * 2.39996f + .4f, q = r * 1.12f + some(i + 40) * Math.max(0, w * .5f - r * 1.1f), k = .7f + .3f * (float) Math.sin(t * .8 + i);
                fill.setColor(Math.round(255 * k) << 24 | (i % 5 == 0 ? 0xFFD79A : 0xF0E4FF));
                c.drawCircle(x + (float) Math.cos(a) * q, y + (float) Math.sin(a) * q * .94f, look.dp(1) * (1.2f + 1.3f * some(i + 7)), fill);
            }
        }
        if (glow == null) shade(x, y, r);
        c.save();
        c.rotate((float) Math.toDegrees(at), x, y);
        fill.setColor(Math.round(255 * strong) << 24);
        fill.setFilterBitmap(true);
        c.drawBitmap(glow, x - glow.getWidth() / 2f, y - glow.getHeight() / 2f, fill);
        ring.setAlpha(Math.round(255 * strong));
        fill.setColor(look.empty);
        c.drawCircle(x, y, r, fill);
        ring.setShader(rim);
        ring.setStrokeWidth(look.dp(1) * (big ? 3 : 2.4f));
        c.drawCircle(x, y, r, ring);
        c.restore();
        // Yang besar bernapas pelan; yang kecil hanya bergerak selagi ada yang ditunggu.
        if (moves && (state == WORK || state == ASK || big)) postInvalidateDelayed(state == WORK || state == BORN ? 16 : 50);
    }
}
