package id.voriella.voriella;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.KeyguardManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;

/** Charger baru dicolok: Voriella menerima alirannya sebentar, juga di atas layar kunci. Tidak menampilkan apa pun selain persentase baterai. Disentuh atau dicabut: hilang. */
public final class IsiDayaActivity extends Activity {
    private static final int SHOWN = 4200, OUT = 350;

    private final BroadcastReceiver pulled = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            leave();
        }
    };
    private View all;
    private boolean leaving;

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("isidaya", MODE_PRIVATE);
    }

    static boolean on(Context c) {
        return prefs(c).getBoolean("tampil", true);
    }

    /** Juga di layar kunci. Bawaannya tidak: animasi pabrik di sana bisa memuat pilihan mode isi daya, dan berhenti begitu yang ini tampil. */
    static boolean locked(Context c) {
        return prefs(c).getBoolean("kunci", false);
    }

    static void set(Context c, boolean on, boolean locked) {
        prefs(c).edit().putBoolean("tampil", on).putBoolean("kunci", locked).apply();
    }

    static void plugged(Context c) {
        if (on(c) && (locked(c) || !c.getSystemService(KeyguardManager.class).isKeyguardLocked())) open(c, -1);
    }

    /** level: -1 berarti isi baterai sebenarnya. */
    static void open(Context c, int level) {
        try {
            c.startActivity(new Intent(c, IsiDayaActivity.class).putExtra("isi", level).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION));
        } catch (RuntimeException e) {
            Log.w("Voriella", "voriella: isi daya", e);
        }
    }

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        int asked = getIntent().getIntExtra("isi", -1), level = asked >= 0 ? asked : getSystemService(BatteryManager.class).getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY);
        FrameLayout f = new FrameLayout(this);
        f.addView(new Flow(this, level));
        Karakter pet = new Karakter(this);
        pet.setClickable(false);
        pet.wear(Karakter.form(this));
        pet.mood(level <= 15 ? Karakter.SLEEP : Karakter.HAPPY);
        if (ValueAnimator.areAnimatorsEnabled()) {
            // Melompat kecil saat lingkarannya selesai terisi.
            pet.setScaleX(.8f);
            pet.setScaleY(.8f);
            pet.animate().scaleX(1).scaleY(1).setStartDelay(150).setDuration(700).setInterpolator(new OvershootInterpolator(2.2f));
        }
        int side = Math.max(1, Math.min(getResources().getDisplayMetrics().widthPixels, getResources().getDisplayMetrics().heightPixels) * 6 / 10 / 256) * 256;
        f.addView(pet, new FrameLayout.LayoutParams(side, side, Gravity.CENTER));
        f.setOnClickListener(v -> leave());
        setContentView(all = f);
        f.setAlpha(0);
        f.animate().alpha(1).setDuration(250);
        f.postDelayed(this::leave, SHOWN);
        registerReceiver(pulled, new IntentFilter(Intent.ACTION_POWER_DISCONNECTED));
        f.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_FULLSCREEN
                | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }

    @Override
    protected void onResume() {
        super.onResume();
        // Karakter di tepi layar menyingkir: cukup satu yang terlihat.
        Panggilan.inside = true;
        Panggilan.look();
    }

    @Override
    protected void onPause() {
        super.onPause();
        Panggilan.inside = false;
        Panggilan.look();
    }

    private void leave() {
        if (leaving) return;
        leaving = true;
        all.animate().alpha(0).setDuration(OUT).withEndAction(() -> {
            finish();
            overridePendingTransition(0, 0);
        });
    }

    @Override
    protected void onDestroy() {
        unregisterReceiver(pulled);
        super.onDestroy();
    }

    /** Aliran cahaya dari bawah, tempat kabelnya, dan lingkaran yang terisi sampai persentasenya. */
    private static final class Flow extends View {
        private static final int N = 46;
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG), text = new Paint(Paint.ANTI_ALIAS_FLAG), glow = new Paint(Paint.DITHER_FLAG);
        private final int level;
        private final long born = SystemClock.uptimeMillis();
        private final float dp = getResources().getDisplayMetrics().density;

        Flow(Context c, int level) {
            super(c);
            this.level = Math.max(0, Math.min(100, level));
            text.setTextAlign(Paint.Align.CENTER);
            text.setColor(0xFFF4EEFF);
            text.setTypeface(new HomeLook(c).face(true));
        }

        @Override
        protected void onSizeChanged(int w, int h, int ow, int oh) {
            glow.setShader(new RadialGradient(w / 2f, h / 2f, Math.max(1, Math.min(w, h) * .75f), new int[] {0x887A4DFF, 0x334B2A9A, 0}, null, Shader.TileMode.CLAMP));
        }

        @Override
        protected void onDraw(Canvas c) {
            boolean moves = ValueAnimator.areAnimatorsEnabled();
            float t = moves ? (SystemClock.uptimeMillis() - born) / 1000f : 2, w = getWidth(), h = getHeight(), r = Math.min(w, h) * .38f, x = w / 2, y = h / 2;
            c.drawColor(0xF2100B1C);
            c.drawPaint(glow);
            p.setStyle(Paint.Style.FILL);
            for (int i = 0; i < N; i++) {
                float seed = (i * .618034f) % 1, at = (t * (.45f + .4f * seed) + i * .37f) % 1, in = at * at;
                float wide = (seed - .5f) * w * .5f * (1 - in) + (float) Math.sin(t * 2 + i) * 6 * dp;
                p.setColor(i % 3 == 0 ? 0xFFFFC98A : i % 3 == 1 ? 0xFFC6AAFA : 0xFFC45CF0);
                p.setAlpha((int) (230 * Math.sin(Math.PI * at) * Math.min(1, t * 2)));
                float s = (1.5f + 3 * seed) * dp, py = h - in * (h - y - r * .55f);
                c.drawRoundRect(x + wide - s / 2, py - s * 3 * (1 + at), x + wide + s / 2, py, s, s, p);
            }
            float full = Math.min(1, t / 1.4f);
            full = 1 - (1 - full) * (1 - full) * (1 - full);
            p.setStyle(Paint.Style.STROKE);
            p.setStrokeCap(Paint.Cap.ROUND);
            p.setStrokeWidth(10 * dp);
            p.setColor(0x33C6AAFA);
            c.drawCircle(x, y, r, p);
            p.setColor(level <= 15 ? 0xFFF08A93 : level >= 100 ? 0xFF7FCBA8 : 0xFFC6AAFA);
            if (level > 0) c.drawArc(x - r, y - r, x + r, y + r, -90, 360 * full * level / 100f, false, p);
            float ring = (t - 1.1f) / .9f;
            if (moves && ring > 0 && ring < 1) {
                p.setAlpha((int) (150 * (1 - ring)));
                p.setStrokeWidth(10 * dp * (1 - ring));
                c.drawCircle(x, y, r * (1 + .28f * ring), p);
            }
            text.setTextSize(52 * dp);
            c.drawText(Math.round(level * full) + "%", x, y - r - 40 * dp, text);
            if (moves) postInvalidateOnAnimation();
        }
    }
}
