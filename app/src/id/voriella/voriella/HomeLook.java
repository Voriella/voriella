package id.voriella.voriella;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Warna, huruf, dan ukuran: abu-ungu yang tenang, selalu gelap. Susunan permukaan, jarak, dan cara menurunkan warnanya
 * mengikuti dsh-Go (github.com/ccch1mneyyy/dsh-Go, f23b35d), sehingga berkas ini AGPL-3.0; kodenya ditulis sendiri.
 */
final class HomeLook {
    private static Typeface plain, strong;

    final Context c;
    /** top, wall: latar atas dan bawah. card: kelompok. glass: yang melayang. accent: tindakan utama dan yang aktif. light: hanya untuk yang sedang menyala. */
    final int empty = 0xFF0B0712, top = 0xFF231F31, wall = 0xFF191727, card = 0x0FFFFFFF, high = 0x1FFFFFFF, line = 0x1AFFFFFF, glass = 0xF02F2A3E, sheet = 0xFF292537,
            bubble = 0xFF3A314D, text = 0xFFEAE8EF, text2 = 0xFFA8A3B4, accent = 0xFFC6AAFA, onAccent = 0xFF211731, light = 0xFFFFD79A, danger = 0xFFE69089,
            blue = 0xFF8CB9D7, green = 0xFF8DBEB7, gold = 0xFFE5C07B, rose = 0xFFE6A9BD;
    private final float density;

    HomeLook(Context c) {
        this.c = c;
        density = c.getResources().getDisplayMetrics().density;
        if (plain == null) {
            strong = weight(600);
            plain = weight(430);
        }
    }

    private Typeface weight(int w) {
        try {
            Typeface t = new Typeface.Builder(c.getAssets(), "Figtree.ttf").setFontVariationSettings("'wght' " + w).setWeight(w).build();
            if (t != null) return t;
        } catch (RuntimeException ignored) {
            // the phone's own then
        }
        return Typeface.create(w > 500 ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL);
    }

    Typeface face(boolean bold) {
        return bold ? strong : plain;
    }

    int dp(float v) {
        return Math.round(v * density);
    }

    GradientDrawable area(int color, float radius, boolean edge) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radius));
        if (edge) d.setStroke(dp(1), line);
        return d;
    }

    /** Permukaan yang melayang di atas isi, dengan tepi terang di atasnya. */
    Drawable glass(float radius) {
        GradientDrawable d = area(glass, radius, true), rim = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[] {0x14FFFFFF, 0, 0});
        rim.setCornerRadius(dp(radius));
        return new android.graphics.drawable.LayerDrawable(new Drawable[] {d, rim});
    }

    /** Latar semua layar: dua pendar lembut di sudut yang berseberangan. */
    Drawable backdrop() {
        return new Drawable() {
            private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.DITHER_FLAG);
            private android.graphics.Shader[] all;

            @Override
            protected void onBoundsChange(android.graphics.Rect b) {
                float w = b.width(), h = b.height();
                all = w == 0 || h == 0 ? null : new android.graphics.Shader[] {new android.graphics.LinearGradient(0, 0, 0, h, top, wall, android.graphics.Shader.TileMode.CLAMP), glow(w, 0, w * 1.05f, 0x4D6F4FA1), glow(0, h, w * 1.08f, 0x5745418C)};
            }

            private android.graphics.Shader glow(float x, float y, float r, int color) {
                int[] k = new int[9];
                for (int i = 0; i < 9; i++) k[i] = Math.round((color >>> 24) * (1 - i / 8f) * (1 - i / 16f)) << 24 | color & 0xFFFFFF;
                return new android.graphics.RadialGradient(x, y, r, k, null, android.graphics.Shader.TileMode.CLAMP);
            }

            @Override
            public void draw(android.graphics.Canvas c) {
                if (all == null) return;
                for (android.graphics.Shader s : all) {
                    p.setShader(s);
                    c.drawRect(getBounds(), p);
                }
            }

            @Override
            public void setAlpha(int a) {
            }

            @Override
            public void setColorFilter(android.graphics.ColorFilter f) {
            }

            @Override
            public int getOpacity() {
                return android.graphics.PixelFormat.OPAQUE;
            }
        };
    }

    Drawable touch(Drawable back, float radius) {
        return new RippleDrawable(ColorStateList.valueOf(text & 0xFFFFFF | 0x26000000), back, area(Color.WHITE, radius, false));
    }

    TextView text(String s, float size, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setTypeface(face(bold));
        return t;
    }

    /** Markdown sederhana. */
    CharSequence styled(String s) {
        Tulisan t = new Tulisan(s);
        android.text.SpannableString all = new android.text.SpannableString(t.text);
        for (int[] p : t.parts)
            all.setSpan(p[0] == Tulisan.BOLD ? new android.text.style.TypefaceSpan(face(true)) : p[0] == Tulisan.ITALIC ? new android.text.style.StyleSpan(android.graphics.Typeface.ITALIC)
                    : new android.text.style.TypefaceSpan("monospace"), p[1], p[2], android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return all;
    }

    ImageView icon(int id, int color, float size) {
        ImageView v = new ImageView(c);
        v.setImageResource(id);
        v.setColorFilter(color);
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(size), dp(size)));
        return v;
    }

    /** An icon to touch. */
    ImageView button(int id, String name, int color, float side, View.OnClickListener l) {
        ImageView v = icon(id, color, side);
        int p = dp((side - 22) / 2);
        v.setPadding(p, p, p, p);
        v.setContentDescription(name);
        v.setBackground(touch(null, side / 2));
        v.setOnClickListener(l);
        return v;
    }

    /** Tombol bulat yang melayang. */
    ImageView floating(int id, String name, View.OnClickListener l) {
        ImageView v = button(id, name, text, 46, l);
        v.setBackground(touch(glass(23), 23));
        return v;
    }

    /** Ikon di kotak kecil berwarna. */
    ImageView chip(int id, int color) {
        ImageView v = icon(id, color, 34);
        int p = dp(7.5f);
        v.setPadding(p, p, p, p);
        v.setBackground(area(color & 0xFFFFFF | 0x2B000000, 10, false));
        return v;
    }

    /** Words to touch, with an icon before them if there is one. */
    View action(int icon, String s, int color, View.OnClickListener l) {
        LinearLayout row = new LinearLayout(c);
        row.setGravity(Gravity.CENTER);
        row.setMinimumHeight(dp(48));
        row.setPadding(dp(6), 0, dp(6), 0);
        row.setBackground(touch(null, 24));
        if (icon != 0) {
            row.addView(icon(icon, color, 20));
            row.addView(new View(c), dp(8), 1);
        }
        row.addView(text(s, 14, color, true));
        row.setOnClickListener(l);
        return row;
    }

    /** Tombol berisi kata, setinggi jempol. main: langkah berikutnya, hanya satu di tiap layar. */
    TextView pill(String s, boolean main, View.OnClickListener l) {
        TextView t = text(s, 16, main ? onAccent : text, true);
        t.setGravity(Gravity.CENTER);
        t.setMinHeight(dp(50));
        t.setPadding(dp(16), dp(6), dp(16), dp(6));
        t.setBackground(touch(area(main ? accent : high, 25, false), 25));
        t.setOnClickListener(l);
        return t;
    }

    LinearLayout column() {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    /** Judul kelompok. */
    TextView group(String s) {
        TextView t = text(s, 14, text2, true);
        t.setPadding(dp(4), dp(22), 0, dp(8));
        t.setAccessibilityHeading(true);
        return t;
    }

    /** Baris-baris yang sekelompok. */
    LinearLayout box() {
        LinearLayout l = column();
        l.setBackground(area(card, 20, true));
        l.setClipToOutline(true);
        return l;
    }

    /** Baris dengan ikon berwarna di depannya. */
    LinearLayout row(int icon, int color, String what, String more, View end, View.OnClickListener l) {
        return lead(row(what, more, end, l), icon, color);
    }

    LinearLayout lead(LinearLayout r, int icon, int color) {
        ImageView i = chip(icon, color);
        ((LinearLayout.LayoutParams) i.getLayoutParams()).rightMargin = dp(12);
        r.addView(i, 0);
        return r;
    }

    /** Satu baris yang seluruhnya bisa diketuk. end: yang di ujungnya, atau null. */
    LinearLayout row(String what, String more, View end, View.OnClickListener l) {
        LinearLayout r = new LinearLayout(c), two = column();
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(dp(62));
        r.setPadding(dp(14), dp(8), dp(14), dp(8));
        two.addView(text(what, 16, text, false));
        if (more != null) two.addView(text(more, 13.5f, text2, false));
        r.addView(two, new LinearLayout.LayoutParams(0, -2, 1));
        if (end != null) {
            LinearLayout.LayoutParams p = end.getLayoutParams() instanceof LinearLayout.LayoutParams ? (LinearLayout.LayoutParams) end.getLayoutParams() : new LinearLayout.LayoutParams(-2, -2);
            p.leftMargin = dp(12);
            r.addView(end, p);
        }
        if (l != null) {
            r.setBackground(touch(null, 18));
            r.setOnClickListener(l);
        }
        return r;
    }

    View rule() {
        View v = new View(c);
        v.setBackgroundColor(line);
        v.setLayoutParams(new LinearLayout.LayoutParams(-1, Math.max(1, dp(1))));
        return v;
    }

    /** Baris dengan sakelar. */
    LinearLayout toggle(String what, String more, boolean on, View.OnClickListener l) {
        View k = new View(c) {
            private final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);

            @Override
            protected void onDraw(android.graphics.Canvas g) {
                float h = getHeight(), r = h / 2;
                p.setColor(on ? accent : high);
                g.drawRoundRect(0, 0, getWidth(), h, r, r, p);
                p.setColor(Color.WHITE);
                g.drawCircle(on ? getWidth() - r : r, r, r - dp(3), p);
            }
        };
        k.setLayoutParams(new LinearLayout.LayoutParams(dp(48), dp(28)));
        LinearLayout r = row(what, more, k, l);
        r.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override
            public void onInitializeAccessibilityNodeInfo(View v, android.view.accessibility.AccessibilityNodeInfo i) {
                super.onInitializeAccessibilityNodeInfo(v, i);
                i.setClassName("android.widget.Switch");
                i.setCheckable(true);
                i.setChecked(on);
            }
        });
        return r;
    }

    static void keyboard(View v, boolean on) {
        InputMethodManager m = v.getContext().getSystemService(InputMethodManager.class);
        if (on) m.showSoftInput(v, 0);
        else m.hideSoftInputFromWindow(v.getWindowToken(), 0);
    }
}
