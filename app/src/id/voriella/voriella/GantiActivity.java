package id.voriella.voriella;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;

import java.io.IOException;

/** Di proses tersendiri, dan selalu dari APK yang asli (Pabrik): mematikan aplikasinya lalu membukanya lagi dengan kode yang dipilih. Juga pintasan untuk pulang. */
public final class GantiActivity extends Activity {
    private static final String BACK = "pulang";

    static void go(Context c) {
        c.startActivity(new Intent(c, GantiActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION));
    }

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        if (getIntent().getBooleanExtra(BACK, false)) try {
            new Pohon(getFilesDir()).use(0);
        } catch (IOException ignored) {
            // pulang tidak menulis apa pun
        }
        Handler h = new Handler(Looper.getMainLooper());
        h.postDelayed(() -> {
            java.util.List<ActivityManager.RunningAppProcessInfo> all = getSystemService(ActivityManager.class).getRunningAppProcesses();
            if (all != null) for (ActivityManager.RunningAppProcessInfo p : all) if (p.processName.equals(getPackageName())) Process.killProcess(p.pid);
        }, 250);
        h.postDelayed(() -> {
            startActivity(new Intent(this, AsistenActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK));
            listens(this, true);
            finish();
            h.postDelayed(() -> {
                listens(this, false);
                System.exit(0);
            }, 1500);
        }, 700);
    }

    /**
     * Layanan asistennya ikut mati, dan bersamanya karakter di tepi layar; begitu juga Kendalikan HP yang sedang menyala. Android menghidupkannya lagi
     * sendiri, tetapi makin lama bila sering terjadi, sampai berjam-jam: diminta begini, ia hidup seketika. Permintaannya dicabut sesudahnya, karena yang
     * menjaganya tetap hidup adalah Android.
     */
    private static void listens(Context c, boolean yes) {
        if (Panggilan.chosen(c)) ask(c, Panggilan.class, yes);
        if (Tangan.wanted(c)) ask(c, Tangan.class, yes);
    }

    private static void ask(Context c, Class<?> what, boolean yes) {
        Intent i = new Intent(c, what);
        try {
            if (yes) c.startService(i);
            else c.stopService(i);
        } catch (RuntimeException e) {
            android.util.Log.w("Voriella", "voriella: layanan", e);  // Android menghidupkannya nanti
        }
    }

    /** Aplikasinya dibuka, dan layanannya belum juga hidup: karena sebab apa pun prosesnya pernah mati. */
    static void revive(Context any) {
        Context c = any.getApplicationContext();
        Handler h = new Handler(Looper.getMainLooper());
        h.postDelayed(() -> {
            boolean ear = Panggilan.chosen(c) && !Panggilan.alive(), hands = Tangan.wanted(c) && !Tangan.on();
            if (ear) ask(c, Panggilan.class, true);
            if (hands) ask(c, Tangan.class, true);
            if (ear || hands) h.postDelayed(() -> {
                if (ear) ask(c, Panggilan.class, false);
                if (hands) ask(c, Tangan.class, false);
            }, 1500);
        }, 2500);
    }
}
