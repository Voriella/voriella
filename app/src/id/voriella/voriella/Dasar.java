package id.voriella.voriella;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Insets;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/** Yang sama di semua layar: latar sampai ke tepi, isi di antara bilah sistem, dan lembar dari bawah. */
abstract class Dasar extends Activity {
    HomeLook look;
    /** Seluruh layar, juga di belakang bilah sistem. */
    FrameLayout all;
    LinearLayout root;
    /** Hanya bila small(). */
    Nebula nebula;

    /** Lembar di atas aplikasi lain, bukan layar penuh. */
    boolean small() {
        return false;
    }

    /** Bahasa saat layar ini dibuat. */
    String made;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        Bahasa.fresh(this);
        made = Kata.code();
        look = new HomeLook(this);
        all = new FrameLayout(this);
        root = look.column();
        if (!small()) all.setBackground(look.backdrop());
        else {
            // Melayang, dengan cahayanya sendiri di belakangnya. Karakternya boleh lewat dari tepinya.
            nebula = new Nebula(this, look, root);
            all.addView(nebula, new FrameLayout.LayoutParams(-1, -1));
            all.setClipChildren(false);
            root.setClipChildren(false);
            root.setClickable(true);
        }
        getWindow().setStatusBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarColor(Color.TRANSPARENT);
        getWindow().setNavigationBarContrastEnforced(false);
        if (Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(false);
        else all.setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        root.setOnApplyWindowInsetsListener((v, i) -> {
            if (small()) {
                int side = 0, bottom = i.getSystemWindowInsetBottom();
                if (Build.VERSION.SDK_INT >= 30) {
                    Insets n = i.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                    side = Math.max(n.left, n.right);
                    bottom = n.bottom;
                }
                FrameLayout.LayoutParams p = (FrameLayout.LayoutParams) v.getLayoutParams();
                p.setMargins(side + look.dp(10), 0, side + look.dp(10), bottom + look.dp(10));
                v.setLayoutParams(p);
                return i;
            }
            if (Build.VERSION.SDK_INT >= 30) {
                Insets n = i.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                v.setPadding(n.left, n.top, n.right, n.bottom);
            } else v.setPadding(i.getSystemWindowInsetLeft(), i.getSystemWindowInsetTop(), i.getSystemWindowInsetRight(), i.getSystemWindowInsetBottom());
            return i;
        });
        all.addView(root, small() ? new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM) : new FrameLayout.LayoutParams(-1, -1));
        setContentView(all);
    }

    @Override
    protected void onResume() {
        super.onResume();
        Panggilan.inside = true;
        if (!made.equals(Kata.code()) && !(this instanceof AsistenActivity)) recreate();
        Panggilan.look();
    }

    @Override
    protected void onPause() {
        Panggilan.inside = false;
        Panggilan.look();
        super.onPause();
    }

    /** Kepala dengan jalan kembali. end: tombol di kanan, atau null. */
    TextView head(String title, String under, View end) {
        LinearLayout h = new LinearLayout(this), two = look.column();
        h.setGravity(Gravity.CENTER_VERTICAL);
        h.setPadding(look.dp(12), look.dp(6), look.dp(12), look.dp(6));
        h.addView(look.floating(R.drawable.layar_kembali, Kata.t("Kembali"), v -> finish()));
        TextView t = look.text(title, 19, look.text, true);
        t.setSingleLine();
        t.setEllipsize(android.text.TextUtils.TruncateAt.END);
        t.setAccessibilityHeading(true);
        two.addView(t);
        if (under != null) two.addView(look.text(under, 13, look.text2, false));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1);
        p.leftMargin = look.dp(12);
        h.addView(two, p);
        if (end != null) h.addView(end);
        root.addView(h);
        return t;
    }

    Lembar sheet(String title) {
        return new Lembar(this, look, title);
    }

    void say(String s) {
        Toast.makeText(getApplicationContext(), s, Toast.LENGTH_LONG).show();
    }

    void browse(String to) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(to)));
        } catch (ActivityNotFoundException e) {
            say(Kata.t("Tidak ada peramban di HP ini."));
        }
    }

    interface Job {
        void run() throws Exception;
    }

    /** Di belakang layar, lalu mengabarkan hasilnya. done dan then boleh null. */
    void later(Job j, String done, Runnable then) {
        new Thread(() -> {
            String said = done;
            try {
                j.run();
            } catch (Exception e) {
                said = e.getMessage() == null ? e.toString() : Kata.t(e.getMessage());
            }
            String s = said;
            runOnUiThread(() -> {
                if (s != null) say(s);
                if (then != null && !isDestroyed()) then.run();
            });
        }, "voriella-catatan").start();
    }

    /** Yang mengubah ruang atau ingatannya menunggu sampai ia selesai bekerja. */
    boolean busy() {
        if (AsistenActivity.working) say(Kata.f("Tunggu {0} selesai dulu.", AsistenAgen.NAME));
        return AsistenActivity.working;
    }
}
