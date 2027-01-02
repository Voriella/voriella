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
            listens(true);
            finish();
            h.postDelayed(() -> {
                listens(false);
                System.exit(0);
            }, 1500);
        }, 700);
    }

    /**
     * Layanan asistennya ikut mati, dan bersamanya karakter di tepi layar. Android menghidupkannya lagi sendiri, tetapi makin lama bila sering terjadi:
     * diminta begini, ia hidup seketika. Permintaannya dicabut sesudahnya, karena yang menjaganya tetap hidup adalah Android.
     */
    private void listens(boolean yes) {
        if (!Panggilan.chosen(this)) return;
        Intent i = new Intent(this, Panggilan.class);
        try {
            if (yes) startService(i);
            else stopService(i);
        } catch (RuntimeException e) {
            android.util.Log.w("Voriella", "voriella: layanan asisten", e);  // Android menghidupkannya nanti
        }
    }
}
