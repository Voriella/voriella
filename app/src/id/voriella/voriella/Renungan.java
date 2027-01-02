package id.voriella.voriella;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Evolusi otomatis: sesekali menilai apakah aplikasinya perlu berubah. Hasilnya hanya usulan; kodenya baru disentuh sesudah pengguna
 * menyetujuinya. Mati sampai pengguna menyalakannya. Pekerjaannya dijalankan layanan AsistenJadwal: titik evolusi dari versi lama juga
 * punya kelas itu, dan melewati nomor pekerjaan yang tidak dikenalnya.
 */
final class Renungan {
    static final int JOB = 8812;
    /** Pilihan jaraknya, hari. */
    static final int[] EVERY = {1, 3, 7};
    private static final long HOUR = 3600000L, DAY = 24 * HOUR;
    private static final String CHANNEL = "voriella-evolusi";
    private static volatile boolean running;
    private static volatile AsistenPercakapan agent;
    /** Layar yang sedang menampilkan keadaannya, atau null. Hanya dari thread layar. */
    static Runnable watching;

    private Renungan() {
    }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("voriella-renungan", Context.MODE_PRIVATE);
    }

    static boolean can() {
        return android.os.Build.VERSION.SDK_INT >= 30;
    }

    /** Jaraknya dalam hari; 0: mati. */
    static int every(Context c) {
        return can() ? prefs(c).getInt("tiap", 0) : 0;
    }

    static void set(Context c, int days) {
        SharedPreferences.Editor e = prefs(c).edit().putInt("tiap", days).remove("ulangi").putString("versi", Perbarui.version(c));
        if (days > 0) e.putLong("berikut", System.currentTimeMillis() + days * DAY);
        e.commit();
        if (days == 0) stop();
        arm(c);
    }

    /** Diminta pengguna: seluruh jaraknya ditinjau lagi, juga yang sudah pernah. */
    static void now(Context c) {
        prefs(c).edit().remove("terakhir").putLong("berikut", System.currentTimeMillis()).commit();
        arm(c);
    }

    static boolean running() {
        return running;
    }

    private static boolean able(Context c) {
        return every(c) > 0 && !AsistenSetelan.gemma(c) && AsistenSetelan.ready(c);
    }

    static void arm(Context c) {
        if (running) return;
        JobScheduler s = c.getSystemService(JobScheduler.class);
        if (!able(c) || proposal(c) != null) {
            s.cancel(JOB);
            return;
        }
        long now = System.currentTimeMillis(), next = prefs(c).getLong("berikut", now + every(c) * DAY);
        // Aplikasinya baru diperbarui, dan yang dipakai masih dari versi lama: tidak menunggu giliran.
        String v = Perbarui.version(c);
        if (!v.equals(prefs(c).getString("versi", v))) {
            Pohon tree = new Pohon(c.getFilesDir());
            Pohon.Titik t = tree.get(tree.active());
            if (t != null && !t.base.equals(v)) next = Math.min(next, now + HOUR);
            prefs(c).edit().putLong("berikut", next).putString("versi", v).commit();
        }
        s.schedule(new JobInfo.Builder(JOB, new ComponentName(c, AsistenJadwal.class)).setMinimumLatency(Math.max(1000, next - now))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setRequiresBatteryNotLow(true).setPersisted(true).build());
    }

    // ---- Usulannya ----

    /** Yang menunggu jawaban pengguna, atau null. */
    static JSONObject proposal(Context c) {
        String s = prefs(c).getString("usulan", "");
        try {
            return s.isEmpty() ? null : new JSONObject(s);
        } catch (JSONException e) {
            return null;
        }
    }

    /** Sekali saja true untuk tiap usulan: ditunjukkan saat aplikasinya dibuka. */
    static boolean unseen(Context c) {
        if (prefs(c).getBoolean("terlihat", true) || proposal(c) == null) return false;
        seen(c);
        return true;
    }

    static void seen(Context c) {
        prefs(c).edit().putBoolean("terlihat", true).apply();
        c.getSystemService(NotificationManager.class).cancel(CHANNEL, 1);
    }

    /** refused: tidak akan diusulkan lagi. */
    static void answered(Context c, boolean refused) {
        JSONObject o = proposal(c);
        SharedPreferences.Editor e = prefs(c).edit().remove("usulan");
        if (refused && o != null) e.putString("ditolak", Usulan.refuse(refused(c), o).toString());
        e.commit();
        seen(c);
        arm(c);
    }

    private static JSONArray refused(Context c) {
        try {
            return new JSONArray(prefs(c).getString("ditolak", "[]"));
        } catch (JSONException e) {
            return new JSONArray();
        }
    }

    static void clear(Context c) {
        AsistenPercakapan a = agent;
        if (a != null) a.stop();
        prefs(c).edit().clear().commit();
        seen(c);
        c.getSystemService(JobScheduler.class).cancel(JOB);
    }

    private static void tell(Context c, String name) {
        NotificationManager m = c.getSystemService(NotificationManager.class);
        m.createNotificationChannel(new NotificationChannel(CHANNEL, Kata.t("Evolusi otomatis"), NotificationManager.IMPORTANCE_DEFAULT));
        m.notify(CHANNEL, 1, new Notification.Builder(c, CHANNEL).setSmallIcon(R.drawable.asisten_mikrofon).setContentTitle(Kata.f("{0} punya usulan", AsistenAgen.NAME)).setContentText(name).setAutoCancel(true)
                .setContentIntent(PendingIntent.getActivity(c, 2, new Intent(c, PohonActivity.class).putExtra(PohonActivity.PROPOSAL, true), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE)).build());
    }

    // ---- Tinjauannya ----

    /** Dipanggil AsistenJadwal di thread layar. */
    static boolean start(AsistenJadwal c, JobParameters p) {
        Bahasa.fresh(c);
        if (running || !able(c) || proposal(c) != null) return false;
        long now = System.currentTimeMillis();
        int days = every(c);
        if (AsistenActivity.working || AsistenDiri.get(c).preparing) {
            prefs(c).edit().putLong("berikut", now + HOUR).commit();
            soon(c);
            return false;
        }
        // Dicatat sebelum dikerjakan: yang membuat aplikasi mati tidak diulang terus-menerus.
        prefs(c).edit().putLong("berikut", now + days * DAY).commit();
        running = true;
        if (watching != null) watching.run();
        new Thread(() -> {
            try {
                String wrong = look(c, now, days);
                boolean again = prefs(c).getBoolean("ulangi", false);
                SharedPreferences.Editor e = prefs(c).edit().putBoolean("ulangi", wrong != null && !again);
                // Gagal karena jaringan atau layanannya: dicoba sekali lagi, tidak lebih.
                if (wrong == null) e.putLong("terakhir", now);
                else if (!again) e.putLong("berikut", now + 6 * HOUR);
                if (every(c) > 0) e.commit();
                if (wrong != null) Log.i("Voriella", "voriella: renungan: " + wrong);
            } catch (Exception e) {
                Log.w("Voriella", "voriella: renungan", e);
            } finally {
                agent = null;
                AsistenDiri.get(c).sleep();
                new Handler(Looper.getMainLooper()).post(() -> {
                    running = false;
                    c.jobFinished(p, false);
                    if (watching != null) watching.run();
                    soon(c);
                });
            }
        }, "voriella-renungan").start();
        return true;
    }

    static void stop() {
        AsistenPercakapan a = agent;
        if (a != null) a.stop();
    }

    private static void soon(Context c) {
        Context app = c.getApplicationContext();
        new Handler(Looper.getMainLooper()).postDelayed(() -> arm(app), 2000);
    }

    /** null bila selesai, dengan atau tanpa usulan. */
    private static String look(Context c, long now, int days) throws Exception {
        AsistenDiri self = AsistenDiri.get(c);
        Pohon tree = new Pohon(c.getFilesDir());
        Pohon.Titik at = tree.get(tree.active());
        String v = Perbarui.version(c), habits = Usulan.habits(new Riwayat(c.getFilesDir()).all(), Math.max(now - 14 * DAY, prefs(c).getLong("terakhir", now - days * DAY)));
        Rilis r = null;
        if (Perbarui.mine(c)) try {
            r = Perbarui.find(c);
        } catch (IOException e) {
            Log.i("Voriella", "voriella: renungan tanpa rilis: " + e.getMessage());
        }
        // Tidak ada yang bisa dinilai: layanan AI-nya tidak dipakai.
        if (habits.isEmpty() && (at == null || at.base.equals(v))) return null;
        List<AsistenAgen.Alat> tools = new ArrayList<>();
        tools.add(new AsistenAgen.Alat("evolusi_usul", "Kirim satu usulan evolusi kepada pengguna. Ia membacanya utuh lalu menyetujui atau menolaknya; sesudah disetujui, isi perubahan menjadi permintaannya kepadamu.",
                "cara", "string", "baru: cabang baru dari yang sedang dipakai. gabung: memasukkan versi Voriella yang terpasang ke titik yang sedang dipakai.",
                "judul", "string", "Judul pendek, paling banyak 50 huruf",
                "alasan", "string", "Kenapa berguna baginya: kebiasaan yang kamu lihat, dan hasil risetmu bila ada. Paling banyak 500 huruf",
                "perubahan", "string", "Apa yang akan berubah di aplikasinya, lengkap dan jelas. Paling banyak 900 huruf") {
            @Override
            String doing(JSONObject in) {
                return Kata.t("Mengusulkan evolusi");
            }

            @Override
            String run(JSONObject in) throws Exception {
                if (proposal(c) != null) throw new IllegalStateException("Cukup satu usulan. Pekerjaanmu selesai.");
                if (every(c) == 0) throw new IllegalStateException("Pengguna mematikan evolusi otomatis.");
                JSONObject o = Usulan.check(in, at, v).put("kapan", System.currentTimeMillis());
                prefs(c).edit().putString("usulan", o.toString()).putBoolean("terlihat", false).commit();
                tell(c, o.getString("judul"));
                return "Terkirim. Pekerjaanmu selesai.";
            }
        });
        AsistenAgen.Layar none = new AsistenAgen.Layar() {
            @Override
            public void text(String more) {
            }

            @Override
            public void step(String what, String outcome) {
            }

            @Override
            public boolean allow(String what) {
                return false;  // tidak ada yang menyetujui
            }
        };
        boolean room = self.installed();
        AsistenOtak brain = AsistenSetelan.brain(c);
        AsistenPercakapan a = agent = room ? self.new Bicara(c, brain, tools, "bangun-" + now, true, new JSONArray(), none) : new AsistenAgen(brain, tools, new JSONArray(), none);
        String tongue = Locale.forLanguageTag(Kata.code()).getDisplayLanguage(new Locale("id"));
        try (Terjaga busy = new Terjaga()) {
            return a.ask(Usulan.question(habits, v, at, tree.all(), r == null ? null : r.version, r == null ? "" : r.notes, refused(c), room && self.internet(), "bahasa " + tongue), AsistenJadwal.time(now), self.notes());
        }
    }
}
