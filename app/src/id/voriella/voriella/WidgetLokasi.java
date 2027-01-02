package id.voriella.voriella;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.location.Location;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.Log;
import android.widget.Toast;

import java.io.IOException;

/**
 * Tombol widget yang memerlukan lokasi HP: dicari sekali, diberikan ke program di ruangnya, lalu berhenti. Tanpa membuka aplikasi dan tanpa layanan AI.
 * Android hanya mengizinkannya karena penggunanya sendiri yang mengetuk, dan menampilkannya sebagai pemberitahuan selama berjalan.
 */
public final class WidgetLokasi extends Service {
    private static final String CHANNEL = "lokasi";

    private boolean busy;

    @Override
    public IBinder onBind(Intent i) {
        return null;
    }

    @Override
    public int onStartCommand(Intent i, int flags, int id) {
        NotificationManager m = getSystemService(NotificationManager.class);
        m.createNotificationChannel(new NotificationChannel(CHANNEL, Kata.t("Lokasi untuk widget"), NotificationManager.IMPORTANCE_LOW));
        Notification n = new Notification.Builder(this, CHANNEL).setSmallIcon(R.drawable.asisten_mikrofon).setContentTitle(Kata.t("Mencari lokasi HP")).build();
        boolean may = AsistenLokasi.allowed(this);
        // Tanpa izin lokasi, Android 14 menolak jenis lokasi, tetapi layanan yang dimulai begini tetap wajib tampil sebentar.
        startForeground(2, n, may || Build.VERSION.SDK_INT < 34 ? ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION : ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE);
        if (busy) return START_NOT_STICKY;
        if (!may) {
            say(Kata.f("Izin lokasi belum diberikan. Buka Setelan HP, Aplikasi, {0}, Izin, Lokasi.", AsistenAgen.NAME));
            done();
            return START_NOT_STICKY;
        }
        busy = true;
        say(Kata.t("Mencari lokasi HP"));
        new Thread(() -> {
            String wrong = null;
            try (Terjaga awake = new Terjaga()) {
                wrong = Widget.located(getApplicationContext(), i, () -> {
                    Location l = AsistenLokasi.find(this, new int[] {-1, 0}, 12_000);
                    if (l == null) throw new IOException(Kata.t("Lokasi belum didapat. Coba di dekat jendela atau di luar."));
                    return AsistenLokasi.given(l);
                });
            } catch (Exception e) {
                Log.w("Voriella", "widget: lokasi", e);
                wrong = Kata.t("Widgetnya gagal diperbarui.");
            }
            String told = wrong;
            new Handler(Looper.getMainLooper()).post(() -> {
                busy = false;
                if (told != null) say(told);
                done();
            });
        }, "widget-lokasi").start();
        return START_NOT_STICKY;
    }

    private void done() {
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    private void say(String s) {
        Toast.makeText(this, s.length() > 160 ? s.substring(0, 160) + "…" : s, Toast.LENGTH_SHORT).show();
    }
}
