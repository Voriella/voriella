package id.voriella.voriella;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.pm.PackageInstaller;
import android.content.pm.PackageManager;
import android.os.Build;
import android.util.Log;

import org.json.JSONException;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/**
 * Memperbarui dirinya dari rilis GitHub. Sidiknya dicocokkan dengan yang ditulis GitHub, dan Android sendiri menolak APK yang tidak
 * ditandatangani kunci yang sama. Sendirinya hanya sehari sekali, lewat Wi-Fi, dan saat ia tidak sedang dipakai.
 */
public final class Perbarui extends JobService {
    static final String REPO = "https://github.com/Voriella/voriella";
    private static final String LATEST = "https://api.github.com/repos/Voriella/voriella/releases/latest", HOME = "id.voriella.voriella";
    private static final int JOB = 8811;
    private static final long DAY = 86400000L;
    private static final String CHANNEL = "voriella-perbarui";
    private static final Object LOCK = new Object();

    /** Kemajuan unduhan, persen. */
    interface Progress {
        void at(int percent);
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("voriella-perbarui", Context.MODE_PRIVATE);
    }

    /** Bangunan orang lain memakai nama paket sendiri, dan tidak diperbarui dari sini. */
    static boolean mine(Context c) {
        return c.getPackageName().equals(HOME);
    }

    static boolean on(Context c) {
        return mine(c) && prefs(c).getBoolean("sendiri", true);
    }

    static void set(Context c, boolean on) {
        prefs(c).edit().putBoolean("sendiri", on).apply();
        arm(c);
    }

    static boolean allowed(Context c) {
        return c.getPackageManager().canRequestPackageInstalls();
    }

    /** Bertahan bila HP dinyalakan ulang; yang sudah terjadwal tidak diulang dari awal. */
    static void arm(Context c) {
        JobScheduler s = c.getSystemService(JobScheduler.class);
        if (!on(c)) s.cancel(JOB);
        else if (s.getPendingJob(JOB) == null) s.schedule(new JobInfo.Builder(JOB, new ComponentName(c, Perbarui.class)).setPeriodic(DAY)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED).setRequiresBatteryNotLow(true).setPersisted(true).build());
    }

    static String version(Context c) {
        try {
            return c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        } catch (PackageManager.NameNotFoundException e) {
            return "";
        }
    }

    // ---- Mencari dan mengunduh: bukan dari thread layar ----

    private static HttpURLConnection connect(String url) throws IOException {
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(15000);
        h.setReadTimeout(30000);
        h.setRequestProperty("User-Agent", "Voriella");
        int code = h.getResponseCode();
        if (code == 200) return h;
        h.disconnect();
        throw new IOException(Kata.f("GitHub menjawab {0}. Coba lagi nanti.", code));
    }

    /** null bila yang terpasang sudah yang terbaru. */
    static Rilis find(Context c) throws IOException {
        HttpURLConnection h = connect(LATEST);
        ByteArrayOutputStream all = new ByteArrayOutputStream();
        try (InputStream in = h.getInputStream()) {
            byte[] b = new byte[8192];
            for (int n; (n = in.read(b)) > 0; ) {
                all.write(b, 0, n);
                if (all.size() > 1 << 20) throw new IOException(Kata.t("Jawaban GitHub tidak dikenali."));
            }
        } finally {
            h.disconnect();
        }
        try {
            Rilis r = new Rilis(new String(all.toByteArray(), StandardCharsets.UTF_8), REPO);
            return r.newer(version(c)) ? r : null;
        } catch (JSONException e) {
            Log.w("Voriella", "voriella: rilis", e);
            throw new IOException(Kata.t("Jawaban GitHub tidak dikenali."));
        }
    }

    private static String sum(File f) throws IOException {
        try (InputStream in = new FileInputStream(f)) {
            MessageDigest d = MessageDigest.getInstance("SHA-256");
            byte[] b = new byte[1 << 16];
            for (int n; (n = in.read(b)) > 0; ) d.update(b, 0, n);
            StringBuilder s = new StringBuilder();
            for (byte x : d.digest()) s.append(String.format("%02x", x));
            return s.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
    }

    /** Yang sudah terunduh utuh tidak diunduh lagi. */
    static File fetch(Context c, Rilis r, Progress p) throws IOException {
        synchronized (LOCK) {
            File f = new File(c.getCacheDir(), "perbarui.apk");
            if (f.length() == r.size && sum(f).equals(r.sum)) return f;
            HttpURLConnection h = connect(r.url);
            long done = 0;
            int told = -1;
            try (InputStream in = h.getInputStream(); OutputStream out = new FileOutputStream(f)) {
                byte[] b = new byte[1 << 16];
                for (int n; (n = in.read(b)) > 0; ) {
                    out.write(b, 0, n);
                    if ((done += n) > r.size) break;
                    int percent = (int) (done * 100 / r.size);
                    if (p != null && percent != told) p.at(told = percent);
                }
            } finally {
                h.disconnect();
            }
            if (done != r.size || !sum(f).equals(r.sum)) {
                f.delete();
                throw new IOException(Kata.t("Unduhannya rusak atau berubah. Coba lagi."));
            }
            PackageInfo i = c.getPackageManager().getPackageArchiveInfo(f.getPath(), 0);
            if (i == null || !c.getPackageName().equals(i.packageName)) {
                f.delete();
                throw new IOException(Kata.t("Unduhannya rusak atau berubah. Coba lagi."));
            }
            return f;
        }
    }

    // ---- Memasang ----

    /** Aplikasinya mati dan terpasang lagi sesudah ini. Android 12 ke atas tidak bertanya lagi bila ia yang memasang dirinya. */
    static void install(Context c, File f) throws IOException {
        PackageInstaller all = c.getPackageManager().getPackageInstaller();
        for (PackageInstaller.SessionInfo old : all.getMySessions()) {
            try {
                all.abandonSession(old.getSessionId());
            } catch (RuntimeException ignored) {
                // baru saja selesai
            }
        }
        PackageInstaller.SessionParams p = new PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL);
        p.setAppPackageName(c.getPackageName());
        p.setSize(f.length());
        if (Build.VERSION.SDK_INT >= 31) p.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED);
        int id = all.createSession(p);
        try (PackageInstaller.Session s = all.openSession(id)) {
            try (InputStream in = new FileInputStream(f); OutputStream out = s.openWrite(Rilis.FILE, 0, f.length())) {
                byte[] b = new byte[1 << 16];
                for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
                s.fsync(out);
            }
            // Android mengisi hasilnya ke Intent ini, jadi harus bisa diubah; tujuannya tetap kelas di aplikasi ini.
            int flags = PendingIntent.FLAG_UPDATE_CURRENT | (Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0);
            s.commit(PendingIntent.getBroadcast(c, 0, new Intent(c, Kabar.class), flags).getIntentSender());
        } catch (IOException | RuntimeException e) {
            try {
                all.abandonSession(id);
            } catch (RuntimeException ignored) {
                // sudah ditutup
            }
            throw e;
        }
    }

    /** Kabar dari pemasang Android. */
    public static final class Kabar extends BroadcastReceiver {
        @Override
        public void onReceive(Context c, Intent i) {
            int s = i.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
            if (s == PackageInstaller.STATUS_SUCCESS || s == PackageInstaller.STATUS_FAILURE_ABORTED) return;
            if (s == PackageInstaller.STATUS_PENDING_USER_ACTION) {
                Intent ask = i.getParcelableExtra(Intent.EXTRA_INTENT);
                if (ask == null) return;
                ask.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                if (AsistenActivity.inFront || Panggilan.inside) c.startActivity(ask);
                else tell(c, Kata.t("Versi baru siap dipasang. Ketuk untuk memasangnya."), ask);
                return;
            }
            Log.w("Voriella", "voriella: pasang " + s + " " + i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE));
            android.widget.Toast.makeText(c, Kata.t("Versi barunya tidak bisa dipasang. Unduh dari GitHub, lalu pasang sendiri."), android.widget.Toast.LENGTH_LONG).show();
        }
    }

    private static void tell(Context c, String what, Intent to) {
        NotificationManager m = c.getSystemService(NotificationManager.class);
        m.createNotificationChannel(new NotificationChannel(CHANNEL, Kata.t("Versi baru"), NotificationManager.IMPORTANCE_LOW));
        m.notify(CHANNEL, 1, new Notification.Builder(c, CHANNEL).setSmallIcon(R.drawable.asisten_mikrofon).setContentTitle(AsistenAgen.NAME).setContentText(what).setAutoCancel(true)
                .setContentIntent(PendingIntent.getActivity(c, 1, to, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE)).build());
    }

    // ---- Sendirinya ----

    /** Sedang dipakai, atau ada container yang akan ikut mati. */
    private static boolean used(Context c) {
        return AsistenActivity.working || AsistenActivity.inFront || Panggilan.inside || AsistenDiri.get(c).preparing || AsistenDiri.get(c).on();
    }

    @Override
    public boolean onStartJob(JobParameters p) {
        if (!on(this)) return false;
        new Thread(() -> {
            try {
                Rilis r = find(this);
                if (r != null) {
                    File f = fetch(this, r, null);
                    if (allowed(this) && !used(this)) install(this, f);
                    else if (!r.version.equals(prefs(this).getString("dikabari", ""))) {
                        prefs(this).edit().putString("dikabari", r.version).apply();
                        tell(this, Kata.f("Versi {0} sudah ada. Ketuk untuk memasangnya.", r.version), TentangActivity.update(this));
                    }
                }
            } catch (IOException | RuntimeException e) {
                Log.w("Voriella", "voriella: perbarui", e);
            }
            jobFinished(p, false);
        }, "voriella-perbarui").start();
        return true;
    }

    @Override
    public boolean onStopJob(JobParameters p) {
        return false;
    }
}
