package id.voriella.voriella;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.PixelFormat;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.animation.DecelerateInterpolator;
import android.widget.TextView;

import java.util.Random;

/** Karakternya di atas aplikasi lain: diketuk untuk memanggil, digeser ke mana saja, dilepas di bawah untuk disembunyikan. Selebihnya ia mengintip dari tepi layar. Hanya di thread utama. */
final class Kawan {
    private final Context ctx;
    private final Runnable tap;
    private final WindowManager windows;
    private final HomeLook look;
    private Karakter pet;
    private WindowManager.LayoutParams at;
    private TextView bin;
    private boolean working, held;

    Kawan(Context c, Runnable tap) {
        ctx = c;
        this.tap = tap;
        windows = c.getSystemService(WindowManager.class);
        look = new HomeLook(c);
    }

    // ---- Setelan ----

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("kawan", Context.MODE_PRIVATE);
    }

    static boolean allowed(Context c) {
        return Settings.canDrawOverlays(c);
    }

    static boolean on(Context c) {
        return prefs(c).getBoolean("tampil", false);
    }

    /** Tepi tempat ia mengintip. */
    static boolean right(Context c) {
        return prefs(c).getBoolean("kanan", true);
    }

    static void set(Context c, boolean on) {
        prefs(c).edit().putBoolean("tampil", on).apply();
        Panggilan.look();
    }

    /** Izinnya hanya bisa diberikan pengguna, di halaman ini. */
    static void ask(Context c) {
        c.startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + c.getPackageName())));
    }

    // ---- Tampil ----

    /** Mengintip: miring, seperempat badannya terlihat. Bekerja: lebih tegak, laptopnya kelihatan. Bagian dari lebar gambarnya. */
    static final float LEAN = 40;
    private static final float PEEK = .415f, WORK = .765f;
    private static final int ANGRY = 4000;
    /** Selama ini ia terlihat utuh sesudah diketuk, sebelum pindah ke lembarnya. */
    static final int GREET = 620;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Random random = new Random();
    private ValueAnimator slide;
    private boolean right, wanted, angry, sad;
    private float lean;
    private long out;  // sampai kapan ia keluar utuh

    boolean shown() {
        return wanted && pet != null;
    }

    /** now: menyingkir seketika, tanpa gerakan. */
    void show(boolean want, boolean now) {
        wanted = want;
        if (!want) {
            if (pet == null) return;
            if (now) remove();
            else leave();
            return;
        }
        if (pet == null) add();
        if (pet == null) return;
        pet.wear(Karakter.form(ctx));
        boolean works = AsistenActivity.working;
        if (works != working) {
            working = works;
            if (works) pet.mood(Karakter.CODE);
            else {
                pet.once(Karakter.HAPPY, 3);
                out = SystemClock.uptimeMillis() + 3000;
                main.postDelayed(home, 3000);
            }
        }
        if (!held) home.run();
    }

    /** Sesudah sapaannya selesai, keluar lewat tepi. */
    private void leave() {
        long left = out - SystemClock.uptimeMillis();
        main.removeCallbacks(home);
        if (left > 0 && !working) {
            main.postDelayed(home, left);
            return;
        }
        if (held) drop();
        go(0, right ? -LEAN : LEAN, 200, this::remove);
    }

    /** Ke tempatnya di tepi, atau pergi bila tidak lagi diperlukan. */
    private final Runnable home = new Runnable() {
        @Override
        public void run() {
            if (pet == null || held) return;
            if (!wanted) {
                leave();
                return;
            }
            long left = out - SystemClock.uptimeMillis();
            if (left > 0) {
                main.removeCallbacks(this);
                main.postDelayed(this, left);
                if (!working) return;
            }
            float l = working ? LEAN / 2 : LEAN;
            go(working ? WORK : PEEK, right ? -l : l, 260, null);
        }
    };

    private final Runnable wave = new Runnable() {
        @Override
        public void run() {
            if (pet == null) return;
            if (!held && pet.still() && out < SystemClock.uptimeMillis()) pet.once(Karakter.WAVE, 2);
            main.postDelayed(this, 60_000 + random.nextInt(60_000));
        }
    };

    private int place(float seen) {
        int w = screen().widthPixels, in = Math.round(at.width * seen);
        return right ? w - in : in - at.width;
    }

    /** seen: bagian yang terlihat dari tepinya, 0 sampai 1. */
    private void go(float seen, float to, int ms, Runnable then) {
        if (slide != null) slide.cancel();
        int x = at.x, y = at.y, toX = place(seen), toY = Math.max(top(), Math.min(low(), at.y));
        float from = lean;
        if (x == toX && y == toY && from == to) {
            if (then != null) then.run();
            return;
        }
        ValueAnimator a = slide = ValueAnimator.ofFloat(0, 1);
        a.setDuration(ms);
        a.setInterpolator(new DecelerateInterpolator());
        a.addUpdateListener(v -> {
            if (pet == null || slide != a) return;
            float f = (float) v.getAnimatedValue();
            at.x = Math.round(x + (toX - x) * f);
            at.y = Math.round(y + (toY - y) * f);
            lean(from + (to - from) * f);
            windows.updateViewLayout(pet, at);
        });
        if (then != null) a.addListener(new AnimatorListenerAdapter() {
            private boolean stopped;

            @Override
            public void onAnimationCancel(Animator x) {
                stopped = true;
            }

            @Override
            public void onAnimationEnd(Animator x) {
                if (!stopped) then.run();
            }
        });
        a.start();
    }

    private void lean(float to) {
        lean = to;
        pet.lean(to, !right && !held);
    }

    /** Layarnya diputar. */
    void turned() {
        if (pet == null) return;
        if (slide != null) slide.cancel();
        height();
        at.x = place(working ? WORK : PEEK);
        windows.updateViewLayout(pet, at);
    }

    private WindowManager.LayoutParams layer(int w, int h) {
        return new WindowManager.LayoutParams(w, h, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT);
    }

    private DisplayMetrics screen() {
        DisplayMetrics d = new DisplayMetrics();
        windows.getDefaultDisplay().getRealMetrics(d);
        return d;
    }

    private int top() {
        return look.dp(40);
    }

    private int low() {
        return screen().heightPixels - at.height - look.dp(56);
    }

    /** Tingginya disimpan sebagai bagian dari layar, supaya tetap masuk akal sesudah diputar. */
    private void height() {
        at.y = Math.max(top(), Math.min(low(), Math.round(prefs(ctx).getFloat("tinggi", .55f) * screen().heightPixels)));
    }

    private void add() {
        // Sebesar yang duduk di atas kotak tulis, supaya pikselnya tetap tajam.
        int side = 256 * Math.max(1, Math.round(look.dp(80) / 256f));
        Karakter k = new Karakter(ctx);
        k.setContentDescription(Kata.f("Panggil {0}", AsistenAgen.NAME));
        k.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
        k.setOnClickListener(v -> greet());
        k.setOnTouchListener(this::touch);
        right = right(ctx);
        at = layer(side, side);
        at.gravity = Gravity.TOP | Gravity.START;
        height();
        at.x = place(0);
        try {
            windows.addView(k, at);
        } catch (RuntimeException e) {
            Log.w("Voriella", "voriella: kawan", e);  // izinnya baru saja dicabut
            return;
        }
        pet = k;
        held = false;
        out = 0;
        working = AsistenActivity.working;
        k.wear(Karakter.form(ctx));
        if (working) k.mood(Karakter.CODE);
        lean(right ? -LEAN : LEAN);
        main.postDelayed(wave, 20_000 + random.nextInt(40_000));
    }

    private void remove() {
        if (slide != null) slide.cancel();
        main.removeCallbacksAndMessages(null);
        View v = pet;
        pet = null;
        held = false;
        bin(false);
        windows.removeView(v);
    }

    /** Diketuk: keluar utuh sambil senang. Lembarnya terbuka bersamaan, tidak menunggu. */
    private void greet() {
        if (!working) {
            pet.once(Karakter.HAPPY, 2);
            out = SystemClock.uptimeMillis() + GREET;
            go(1, 0, 180, null);
        }
        tap.run();
    }

    // ---- Digeser ----

    private float lastX, lastY;
    private final Runnable cross = () -> {
        if (!held) return;
        angry = true;
        face();
    };

    /** Raut mukanya selama diseret. */
    private void face() {
        if (sad) {
            pet.lift(false);
            pet.mood(Karakter.SAD);
        } else if (angry) {
            pet.lift(false);
            pet.mood(Karakter.ANGRY);
        } else pet.lift(true);
    }

    private void drop() {
        held = false;
        main.removeCallbacks(cross);
        bin(false);
        if (working) {
            pet.lift(false);
            pet.mood(Karakter.CODE);
        } else if (angry) pet.once(Karakter.ANGRY, 1);
        else pet.lift(false);
    }

    @SuppressLint("ClickableViewAccessibility")
    private boolean touch(View v, MotionEvent e) {
        if (v != pet) return false;
        switch (e.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                lastX = e.getRawX();
                lastY = e.getRawY();
                held = false;
                return true;
            case MotionEvent.ACTION_MOVE:
                float dx = e.getRawX() - lastX, dy = e.getRawY() - lastY;
                if (!held) {
                    if (Math.hypot(dx, dy) < look.dp(8)) return true;
                    if (slide != null) slide.cancel();
                    held = true;
                    angry = sad = false;
                    out = 0;
                    lean(0);
                    face();
                    bin(true);
                    main.postDelayed(cross, ANGRY);
                }
                lastX += dx;
                lastY += dy;
                // Tergantung di jarinya: kepalanya tepat di bawah sentuhan.
                DisplayMetrics d = screen();
                at.x = Math.round(lastX - at.width / 2f);
                at.y = Math.max(0, Math.min(d.heightPixels - at.height, Math.round(lastY - at.height / 2f)));
                windows.updateViewLayout(pet, at);
                if (over(d) != sad) {
                    sad = !sad;
                    bin.setTextColor(sad ? look.danger : look.text);
                    face();
                }
                return true;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL:
                boolean up = e.getActionMasked() == MotionEvent.ACTION_UP;
                if (!held) {
                    if (up) v.performClick();
                    return true;
                }
                d = screen();
                boolean away = up && over(d);
                right = lastX >= d.widthPixels / 2f;
                drop();
                if (away) {
                    pet.mood(Karakter.SAD);
                    set(ctx, false);
                    android.widget.Toast.makeText(ctx, Kata.t("Disembunyikan. Munculkan lagi di Dirinya."), android.widget.Toast.LENGTH_LONG).show();
                    return true;
                }
                prefs(ctx).edit().putBoolean("kanan", right).putFloat("tinggi", at.y / (float) d.heightPixels).apply();
                if (angry) {
                    out = SystemClock.uptimeMillis() + 700;
                    go(.9f, 0, 260, null);
                }
                home.run();
                return true;
            default:
                return true;
        }
    }

    /** Jarinya di dekat tempat menyembunyikan: tengah bawah. */
    private boolean over(DisplayMetrics d) {
        return lastY > d.heightPixels - look.dp(170) && Math.abs(lastX - d.widthPixels / 2f) < look.dp(120);
    }

    private void bin(boolean yes) {
        if (yes == (bin != null)) return;
        if (!yes) {
            windows.removeView(bin);
            bin = null;
            return;
        }
        TextView t = look.text(Kata.t("Lepas di sini untuk menyembunyikan"), 14, look.text, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(look.dp(18), 0, look.dp(18), 0);
        t.setBackground(look.area(look.sheet, 24, true));
        WindowManager.LayoutParams p = layer(-2, look.dp(48));
        p.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
        p.y = look.dp(64);
        windows.addView(bin = t, p);
    }
}
