package id.voriella.voriella;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntConsumer;

/**
 * Pohon evolusi sebagai pohon sungguhan: tumbuh dari bawah, dahannya menipis ke pucuk, daunnya bergoyang, dan cahaya mengalir ke titik yang dipakai.
 * Digambar di sini; yang disentuh dan dibaca TalkBack adalah tulisan tiap titiknya.
 */
final class PohonView extends ViewGroup {
    private static final int SLOT = 128, LEVEL = 172, TOP = 190, BOTTOM = 190, GROW = 1500, STEPS = 20;
    private static final int[] LEAVES = {0xFFB79BF2, 0xFFD79BE0, 0xFFE6A9BD, 0xFFF0BE9A, 0xFFE5C07B};

    private static final class Node {
        int id, parent, depth, size = 1;  // size: banyak titik di atasnya, dengan dirinya
        float slot, x, y;
        boolean path;  // di jalan dari akar ke yang dipakai
        TextView label;
        final List<Node> up = new ArrayList<>();
    }

    private final HomeLook look;
    private final IntConsumer tap;
    private final Paint line = new Paint(Paint.ANTI_ALIAS_FLAG), fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path leaf = new Path(), star = new Path(), way = new Path();
    private final List<Node> all = new ArrayList<>();
    private final Karakter pet;
    private final int side;
    private Node root, used;
    private int slot, slots, deep, least, lowest;
    private long start;

    PohonView(Context c, HomeLook look, IntConsumer tap) {
        super(c);
        this.look = look;
        this.tap = tap;
        setWillNotDraw(false);
        setClipChildren(false);
        line.setStyle(Paint.Style.STROKE);
        line.setStrokeCap(Paint.Cap.ROUND);
        float s = look.dp(10);
        leaf.moveTo(0, 0);
        leaf.cubicTo(s * .35f, -s * .55f, s * 1.05f, -s * .5f, s * 1.5f, 0);
        leaf.cubicTo(s * 1.05f, s * .5f, s * .35f, s * .55f, 0, 0);
        for (int i = 0; i < 8; i++) {
            double a = Math.PI / 4 * i - Math.PI / 2, r = i % 2 == 0 ? 1 : .34;
            if (i == 0) star.moveTo((float) (Math.cos(a) * r), (float) (Math.sin(a) * r));
            else star.lineTo((float) (Math.cos(a) * r), (float) (Math.sin(a) * r));
        }
        star.close();
        side = 256 * Math.max(1, Math.round(look.dp(80) / 256f));
        pet = new Karakter(c);
        pet.wear(Karakter.form(c));
    }

    /** Bidang yang terlihat: pohonnya sedikitnya sebesar itu. */
    void room(int w, int h) {
        if (w == least && h == lowest) return;
        least = w;
        lowest = h;
        requestLayout();
    }

    void show(List<Pohon.Titik> points, int active, boolean grows) {
        removeAllViews();
        all.clear();
        Map<Integer, Node> by = new HashMap<>();
        root = add(0, null, AsistenAgen.NAME, active == 0, by);
        for (Pohon.Titik t : points) {
            Node p = by.get(t.parent);
            add(t.id, p == null ? root : p, t.name, t.id == active, by);
        }
        used = by.containsKey(active) ? by.get(active) : root;
        for (int i = all.size() - 1; i > 0; i--) by.get(all.get(i).parent).size += all.get(i).size;
        for (Node n = used; ; n = by.get(n.parent)) {
            n.path = true;
            if (n == root) break;
        }
        slots = 0;
        place(root);
        addView(pet);
        pet.once(Karakter.HAPPY, 1);
        start = grows && ValueAnimator.areAnimatorsEnabled() ? SystemClock.uptimeMillis() : 0;
        requestLayout();
        invalidate();
    }

    private Node add(int id, Node parent, String name, boolean now, Map<Integer, Node> by) {
        Node n = new Node();
        n.id = id;
        n.parent = parent == null ? 0 : parent.id;
        n.depth = parent == null ? 0 : parent.depth + 1;
        deep = parent == null ? 0 : Math.max(deep, n.depth);
        if (parent != null) parent.up.add(n);
        TextView t = look.text(name, 13.5f, now ? look.light : look.text, true);
        t.setGravity(Gravity.CENTER_HORIZONTAL);
        t.setMaxLines(2);
        t.setEllipsize(TextUtils.TruncateAt.END);
        // Bulatan di atas tulisannya ikut bisa disentuh.
        t.setPadding(look.dp(4), look.dp(68), look.dp(4), look.dp(6));
        t.setShadowLayer(look.dp(4), 0, 0, 0xFF191727);
        t.setContentDescription(now ? Kata.f("{0}, sedang dipakai", name) : name);
        t.setOnClickListener(v -> tap.accept(id));
        n.label = t;
        addView(t);
        all.add(n);
        by.put(id, n);
        return n;
    }

    /** Daun di kolomnya sendiri; induk di tengah anak-anaknya. */
    private void place(Node n) {
        for (Node u : n.up) place(u);
        n.slot = n.up.isEmpty() ? slots++ : (n.up.get(0).slot + n.up.get(n.up.size() - 1).slot) / 2;
    }

    @Override
    protected void onMeasure(int w, int h) {
        // Merapat supaya muat selebar layar, sampai batas nama-namanya masih terbaca.
        slot = Math.max(look.dp(92), Math.min(look.dp(SLOT), (least - look.dp(16)) / Math.max(1, slots)));
        int wide = Math.max(least, slot * slots + look.dp(16)), high = Math.max(lowest, look.dp(TOP + BOTTOM + LEVEL * deep));
        for (Node n : all) n.label.measure(MeasureSpec.makeMeasureSpec(slot - look.dp(8), MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
        pet.measure(MeasureSpec.makeMeasureSpec(side, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(side, MeasureSpec.EXACTLY));
        setMeasuredDimension(wide, high);
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        float left = (r - l - slot * (slots - 1)) / 2f;
        for (Node n : all) {
            // Sedikit tak beraturan, selalu sama untuk titik yang sama.
            n.x = left + n.slot * slot + (n == root || n.up.size() > 1 ? 0 : look.dp((n.id * 37 % 17) - 8));
            n.y = b - t - look.dp(BOTTOM) - n.depth * look.dp(LEVEL) - (n == root ? 0 : look.dp(n.id * 53 % 27));
            int w = n.label.getMeasuredWidth(), x = Math.round(n.x - w / 2f), y = Math.round(n.y - look.dp(34));
            n.label.layout(x, y, x + w, y + n.label.getMeasuredHeight());
        }
        int x = Math.round(used.x - side / 2f), y = Math.round(used.y - look.dp(radius(used)) + look.dp(5) - side * (1 - Karakter.EMPTY));
        pet.layout(x, y, x + side, y + side);
    }

    /** Titik yang dipakai, supaya layarnya bisa dibuka di sana. */
    float[] at() {
        return new float[] {used.x, used.y};
    }

    private float radius(Node n) {
        return n == root ? 30 : 23;
    }

    private static float ease(float v) {
        float u = 1 - Math.max(0, Math.min(1, v));
        return 1 - u * u * u;
    }

    private static int mix(int a, int b, float v) {
        int r = 0;
        for (int s = 0; s < 32; s += 8) r |= Math.round((a >>> s & 255) + ((b >>> s & 255) - (a >>> s & 255)) * v) << s;
        return r;
    }

    private static int fade(int color, float a) {
        return Math.round(255 * Math.max(0, Math.min(1, a))) << 24 | color & 0xFFFFFF;
    }

    private static int tint(int depth) {
        return LEAVES[Math.min(depth, LEAVES.length - 1)];
    }

    private static float cubic(float a, float b, float c, float d, float t) {
        float u = 1 - t;
        return u * u * u * a + 3 * u * u * t * b + 3 * u * t * t * c + t * t * t * d;
    }

    /** Titik di dahan dari p ke n, 0 di pangkal dan 1 di pucuknya. */
    private float x(Node p, Node n, float t) {
        return cubic(p.x, p.x, n.x, n.x, t);
    }

    private float y(Node p, Node n, float t) {
        float d = p.y - n.y;
        return cubic(p.y, p.y - d * .6f, n.y + d * .42f, n.y, t);
    }

    @Override
    protected void onDraw(Canvas c) {
        boolean moves = ValueAnimator.areAnimatorsEnabled();
        long now = SystemClock.uptimeMillis();
        float t = moves ? now % 3_600_000 / 1000f : 0, grown = start == 0 ? 1 : Math.min(1, (now - start) / (float) GROW);
        ground(c);
        for (Node n : all) for (Node u : n.up) branch(c, n, u, ease(grown * (deep + 1) - n.depth), t);
        for (Node n : all) orb(c, n, ease(grown * (deep + 1) - n.depth + 1 - (n == root ? 0 : .75f)), t);
        flies(c, t);
        for (Node n : all) plate(c, n, ease(grown * (deep + 1) - n.depth + .2f));
        for (Node n : all) n.label.setAlpha(ease(grown * (deep + 1) - n.depth + .2f));
        pet.setAlpha(ease(grown * (deep + 1) - used.depth));
        if (moves && isShown()) postInvalidateDelayed(grown < 1 ? 16 : 33);
    }

    /** Tanah yang berpendar dan akar yang memudar ke bawah. */
    private void ground(Canvas c) {
        float x = root.x, y = root.y + look.dp(20), r = look.dp(190);
        c.save();
        c.scale(1, .36f, x, y);
        fill.setShader(new RadialGradient(x, y, r, new int[] {0x66745BB0, 0x2E5A4690, 0}, null, Shader.TileMode.CLAMP));
        c.drawCircle(x, y, r, fill);
        c.restore();
        fill.setShader(null);
        for (int i = 0; i < 7; i++) {
            float s = (i - 3) / 3f, ex = x + s * look.dp(118), ey = y + look.dp(70 - Math.abs(s) * 34);
            float px = x, py = root.y;
            for (int k = 1; k <= 12; k++) {
                float v = k / 12f, qx = cubic(x, x + s * look.dp(14), ex - s * look.dp(40), ex, v), qy = cubic(root.y, root.y + look.dp(34), ey - look.dp(6), ey, v);
                line.setColor(mix(0xFF7C66AE, 0xFF211C30, ease(v)));
                line.setStrokeWidth(look.dp(1) * (5.5f * (1 - v) + .8f));
                c.drawLine(px, py, qx, qy, line);
                px = qx;
                py = qy;
            }
        }
    }

    private void branch(Canvas c, Node p, Node n, float g, float t) {
        if (g <= 0) return;
        float thick = look.dp(1) * (4 + 2.6f * (float) Math.sqrt(n.size)), thin = look.dp(1) * (n.up.isEmpty() ? 2.6f : 3.4f + 1.6f * (float) Math.sqrt(n.size - 1));
        int low = mix(0xFF6E5599, tint(p.depth), .28f), high = mix(0xFF8A6DBB, tint(n.depth), .5f);
        // Pendarnya satu garis utuh: potongan yang tembus pandang akan tampak berbuku-buku.
        way.rewind();
        way.moveTo(p.x, p.y);
        for (int k = 1; k <= STEPS; k++) way.lineTo(x(p, n, g * k / STEPS), y(p, n, g * k / STEPS));
        for (int k = 1; k <= 3; k++) {
            line.setColor(fade(n.path ? look.gold : high, n.path ? .06f : .04f));
            line.setStrokeWidth(thick + look.dp(5) * k);
            c.drawPath(way, line);
        }
        float px = p.x, py = p.y;
        for (int k = 1; k <= STEPS; k++) {
            float v = g * k / STEPS, qx = x(p, n, v), qy = y(p, n, v);
            line.setColor(mix(low, high, v));
            line.setStrokeWidth(thick + (thin - thick) * v);
            c.drawLine(px, py, qx, qy, line);
            px = qx;
            py = qy;
        }
        for (int i = 0; i < 7; i++) {
            float v = .22f + i * .08f, open = ease((g - v) * 4);
            if (open <= 0) continue;
            twig(c, p, n, v, i, open, t);
        }
        if (n.path && g >= 1) for (int i = 0; i < 3; i++) {
            float v = (t * .22f + i / 3f) % 1, a = (float) Math.sin(Math.PI * v);
            fill.setColor(fade(look.light, .22f * a));
            c.drawCircle(x(p, n, v), y(p, n, v), look.dp(7), fill);
            fill.setColor(fade(0xFFFFF3DC, .95f * a));
            c.drawCircle(x(p, n, v), y(p, n, v), look.dp(1) * 2.2f, fill);
        }
    }

    /** Ranting kecil dengan dua daun, berselang kiri dan kanan. */
    private void twig(Canvas c, Node p, Node n, float v, int i, float open, float t) {
        float x = x(p, n, v), y = y(p, n, v), dx = x(p, n, v + .02f) - x, dy = y(p, n, v + .02f) - y;
        int odd = (n.id * 7 + i * 13) % 10, hand = (i + n.id) % 2 == 0 ? 1 : -1;
        float turn = (float) Math.toDegrees(Math.atan2(dy, dx)) + hand * (42 + odd * 2.5f) + (float) Math.sin(t * 1.1f + i * 1.7f + n.id) * 5, far = look.dp(9 + odd) * open;
        c.save();
        c.translate(x, y);
        c.rotate(turn);
        line.setColor(mix(0xFF8A6DBB, tint(n.depth), .4f));
        line.setStrokeWidth(look.dp(1) * 1.5f);
        c.drawLine(0, 0, far, 0, line);
        c.translate(far, 0);
        for (int k = 0; k < 2; k++) {
            c.save();
            c.rotate((k == 0 ? -14 : 44) * hand + (float) Math.sin(t * 1.6f + k * 2 + i) * 6);
            float s = open * (k == 0 ? 1 : .72f) * (.8f + odd * .035f);
            c.scale(s, s);
            fill.setColor(fade(mix(tint(n.depth), tint(n.depth + 1), (odd + k * 3) / 13f), k == 0 ? .92f : .7f));
            c.drawPath(leaf, fill);
            line.setColor(0x2EFFFFFF);
            line.setStrokeWidth(look.dp(1) * .8f);
            c.drawLine(look.dp(2), 0, look.dp(11), 0, line);
            c.restore();
        }
        c.restore();
    }

    private void orb(Canvas c, Node n, float g, float t) {
        if (g <= 0) return;
        boolean now = n == used;
        int color = now ? look.light : n == root ? look.accent : tint(n.depth);
        float r = look.dp(radius(n)) * g, halo = r * (now ? 2.5f + .22f * (float) Math.sin(t * 2.1f) : 1.75f);
        fill.setShader(new RadialGradient(n.x, n.y, halo, new int[] {fade(color, now ? .5f : .26f), fade(color, now ? .14f : .07f), fade(color, 0)}, new float[] {.3f, .62f, 1}, Shader.TileMode.CLAMP));
        c.drawCircle(n.x, n.y, halo, fill);
        fill.setShader(new LinearGradient(n.x, n.y - r, n.x, n.y + r, mix(0xFF3A314D, color, now ? .38f : .24f), 0xFF1E1A2B, Shader.TileMode.CLAMP));
        c.drawCircle(n.x, n.y, r, fill);
        fill.setShader(null);
        line.setColor(fade(color, n.path || now ? 1 : .72f));
        line.setStrokeWidth(look.dp(1) * (now ? 2.6f : 1.8f));
        c.drawCircle(n.x, n.y, r, line);
        line.setColor(0x38FFFFFF);
        line.setStrokeWidth(look.dp(1) * 1.4f);
        float e = r * .76f;
        c.drawArc(n.x - e, n.y - e, n.x + e, n.y + e, 205, 62, false, line);
        c.save();
        c.translate(n.x, n.y);
        float s = r * (.5f + (now ? .05f * (float) Math.sin(t * 2.1f) : 0));
        c.scale(s, s);
        fill.setColor(fade(color, now ? 1 : .85f));
        c.drawPath(star, fill);
        c.restore();
    }

    /** Alas tulisannya, supaya dahan di belakangnya tidak mengganggu. */
    private void plate(Canvas c, Node n, float g) {
        android.text.Layout l = n.label.getLayout();
        if (l == null || g <= 0) return;
        float w = 0;
        for (int i = 0; i < l.getLineCount(); i++) w = Math.max(w, l.getLineWidth(i));
        w = w / 2 + look.dp(9);
        float top = n.label.getTop() + n.label.getPaddingTop() - look.dp(4), low = n.label.getBottom() - n.label.getPaddingBottom() + look.dp(4), r = Math.min(look.dp(13), (low - top) / 2);
        fill.setColor(fade(0xFF231E33, .9f * g));
        c.drawRoundRect(n.x - w, top, n.x + w, low, r, r, fill);
        line.setColor(fade(n == used ? look.light : 0xFFFFFFFF, (n == used ? .45f : .1f) * g));
        line.setStrokeWidth(look.dp(1));
        c.drawRoundRect(n.x - w, top, n.x + w, low, r, r, line);
    }

    /** Kunang-kunang. */
    private void flies(Canvas c, float t) {
        int w = getWidth(), h = getHeight();
        for (int i = 0; i < 16; i++) {
            float x = w * ((i * 61 % 97) / 97f) + look.dp(16) * (float) Math.sin(t * .31f + i * 2.3f), y = h - look.dp(60) - (h - look.dp(120)) * ((i * 43 % 89) / 89f) + look.dp(20) * (float) Math.sin(t * .23f + i);
            float a = .12f + .4f * (.5f + .5f * (float) Math.sin(t * (.8f + i % 5 * .17f) + i * 1.9f));
            fill.setColor(fade(i % 3 == 0 ? look.light : 0xFFD9CCF7, a * .25f));
            c.drawCircle(x, y, look.dp(4), fill);
            fill.setColor(fade(i % 3 == 0 ? look.light : 0xFFD9CCF7, a));
            c.drawCircle(x, y, look.dp(1) * 1.2f, fill);
        }
    }
}
