package id.voriella.voriella;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Insets;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/** Lembar dari bawah, dalam jangkauan jempol: pertanyaan, pilihan, dan isian. */
final class Lembar {
    /** Yang muncul tiba-tiba di bawah jari tidak boleh langsung terjawab. */
    private static final int GUARD = 450;

    final HomeLook look;
    final LinearLayout body;
    private final Dialog dialog;
    private final LinearLayout buttons;
    private long shown;

    Lembar(Activity a, HomeLook look, String title) {
        this.look = look;
        dialog = new Dialog(a, R.style.Lembar);
        body = look.column();
        TextView t = look.text(title, 20, look.text, true);
        t.setAccessibilityHeading(true);
        t.setTextIsSelectable(true);
        body.addView(t);
        body.setPadding(look.dp(20), look.dp(14), look.dp(20), look.dp(6));
        int most = a.getResources().getDisplayMetrics().heightPixels * 62 / 100;
        ScrollView s = new ScrollView(a) {
            @Override
            protected void onMeasure(int w, int h) {
                int room = MeasureSpec.getMode(h) == MeasureSpec.UNSPECIFIED ? most : Math.min(most, MeasureSpec.getSize(h));
                super.onMeasure(w, MeasureSpec.makeMeasureSpec(room, MeasureSpec.AT_MOST));
            }
        };
        s.addView(body);
        buttons = new LinearLayout(a);
        // Tulisan tombol bisa dua baris: tingginya disamakan, bukan digeser ke garis tulisan tombol sebelahnya.
        buttons.setBaselineAligned(false);
        buttons.setPadding(look.dp(16), look.dp(14), look.dp(16), look.dp(18));
        LinearLayout sheet = look.column();
        GradientDrawable g = look.area(look.sheet, 0, false);
        float r = look.dp(28);
        g.setCornerRadii(new float[] {r, r, r, r, 0, 0, 0, 0});
        sheet.setBackground(g);
        sheet.setClickable(true);
        View grip = new View(a);
        grip.setBackground(look.area(look.high, 2, false));
        LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(look.dp(36), look.dp(4));
        at.gravity = Gravity.CENTER_HORIZONTAL;
        at.topMargin = look.dp(10);
        sheet.addView(grip, at);
        sheet.addView(s, new LinearLayout.LayoutParams(-1, -2, 1));
        sheet.addView(buttons);
        FrameLayout all = new FrameLayout(a);
        all.addView(sheet, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        all.setOnClickListener(v -> {
            if (cancels) dialog.cancel();
        });
        all.setOnApplyWindowInsetsListener((v, i) -> {
            int bottom, top;
            if (Build.VERSION.SDK_INT >= 30) {
                Insets n = i.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                bottom = n.bottom;
                top = n.top;
            } else {
                bottom = i.getSystemWindowInsetBottom();
                top = i.getSystemWindowInsetTop();
            }
            sheet.setPadding(0, 0, 0, bottom);
            v.setPadding(0, top, 0, 0);
            return i;
        });
        dialog.setContentView(all, new ViewGroup.LayoutParams(-1, -1));
        android.view.Window w = dialog.getWindow();
        w.setLayout(-1, -1);
        w.setNavigationBarColor(look.sheet);
        w.setNavigationBarContrastEnforced(false);
        w.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        if (Build.VERSION.SDK_INT >= 30) w.setDecorFitsSystemWindows(false);
    }

    private boolean cancels = true;

    Lembar text(String s) {
        TextView t = look.text(s, 15.5f, look.text2, false);
        t.setTextIsSelectable(true);
        t.setLineSpacing(0, 1.15f);
        return view(t, 8);
    }

    Lembar view(View v, int above) {
        LinearLayout.LayoutParams p = v.getLayoutParams() instanceof LinearLayout.LayoutParams ? (LinearLayout.LayoutParams) v.getLayoutParams() : new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = look.dp(above);
        body.addView(v, p);
        return this;
    }

    /** Pilihan yang seluruh barisnya bisa diketuk; lembarnya lalu tertutup. */
    Lembar choice(String what, String more, Runnable r) {
        return view(look.row(what, more, null, v -> press(true, r)), 0);
    }

    private void press(boolean close, Runnable r) {
        if (SystemClock.uptimeMillis() - shown < GUARD) return;
        if (close) dialog.dismiss();
        if (r != null) r.run();
    }

    private Lembar put(String s, boolean main, boolean close, Runnable r) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -1, 1);
        if (buttons.getChildCount() > 0) p.leftMargin = look.dp(10);
        buttons.addView(look.pill(s, main, v -> press(close, r)), p);
        return this;
    }

    Lembar quiet(String s, Runnable r) {
        return put(s, false, true, r);
    }

    Lembar main(String s, Runnable r) {
        return put(s, true, true, r);
    }

    /** Lembarnya tetap terbuka: isiannya mungkin belum benar. */
    Lembar check(String s, Runnable r) {
        return put(s, true, false, r);
    }

    /** Harus dijawab dengan tombol; tombol kembali berarti r. */
    Lembar must(Runnable r) {
        cancels = false;
        dialog.setCanceledOnTouchOutside(false);
        dialog.setOnCancelListener(d -> r.run());
        return this;
    }

    Lembar secret() {
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        return this;
    }

    Lembar show() {
        if (buttons.getChildCount() == 0) buttons.setPadding(0, 0, 0, look.dp(12));
        shown = SystemClock.uptimeMillis();
        dialog.show();
        return this;
    }

    void close() {
        dialog.dismiss();
    }
}
