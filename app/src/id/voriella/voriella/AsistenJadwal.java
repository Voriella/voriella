package id.voriella.voriella;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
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

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Voriella bangun sendiri. Jadwalnya dibuat olehnya, tetapi dipegang di sini: tiap bangun memakai API yang dibayar pengguna, jadi
 * jumlahnya dibatasi di luar jangkauannya, dan pengguna bisa mematikannya.
 */
public final class AsistenJadwal extends JobService {
    private static final int JOB = 8810, MOST = 20;
    /** Bangun sendiri paling banyak dalam sehari, dan jarak terpendeknya dalam menit. */
    static final int DAILY = 6, APART = 60;
    private static final String CHANNEL = "voriella";
    private static final Object LOCK = new Object();
    private static volatile boolean running;  // menjadwalkan pekerjaan yang sedang jalan akan menghentikannya

    private volatile AsistenPercakapan agent;

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("voriella-jadwal", Context.MODE_PRIVATE);
    }

    static JSONArray all(Context c) {
        try {
            return new JSONArray(prefs(c).getString("jadwal", "[]"));
        } catch (JSONException e) {
            return new JSONArray();
        }
    }

    private static void save(Context c, JSONArray a) {
        prefs(c).edit().putString("jadwal", a.toString()).commit();
    }

    static boolean on(Context c) {
        return prefs(c).getBoolean("boleh", true);
    }

    static void allow(Context c, boolean yes) {
        prefs(c).edit().putBoolean("boleh", yes).commit();
        arm(c);
    }

    static void clear(Context c) {
        synchronized (LOCK) {
            save(c, new JSONArray());
            prefs(c).edit().remove("pesan").commit();
        }
        arm(c);
    }

    /** Yang dikabarkannya selagi pengguna tidak ada; sekali dibaca lalu kosong. */
    static JSONArray told(Context c) {
        synchronized (LOCK) {
            try {
                JSONArray a = new JSONArray(prefs(c).getString("pesan", "[]"));
                prefs(c).edit().remove("pesan").commit();
                return a;
            } catch (JSONException e) {
                return new JSONArray();
            }
        }
    }

    /** Menyuruh Android membangunkan pada jadwal terdekat. Bertahan bila HP dinyalakan ulang. */
    static void arm(Context c) {
        if (running) return;
        JobScheduler s = c.getSystemService(JobScheduler.class);
        long next = Long.MAX_VALUE;
        JSONArray a = all(c);
        for (int i = 0; i < a.length(); i++) next = Math.min(next, a.optJSONObject(i).optLong("kapan", Long.MAX_VALUE));
        if (next == Long.MAX_VALUE || !on(c) || AsistenSetelan.gemma(c) || !AsistenSetelan.ready(c)) {
            s.cancel(JOB);
            return;
        }
        if (spent(c) >= DAILY) next = Math.max(next, tomorrow());
        s.schedule(new JobInfo.Builder(JOB, new ComponentName(c, AsistenJadwal.class)).setMinimumLatency(Math.max(1000, next - System.currentTimeMillis()))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY).setPersisted(true).build());
    }

    private static String day() {
        return new SimpleDateFormat("yyyyMMdd", Locale.ROOT).format(new Date());
    }

    private static long tomorrow() {
        java.util.Calendar k = java.util.Calendar.getInstance();
        k.add(java.util.Calendar.DATE, 1);
        k.set(java.util.Calendar.HOUR_OF_DAY, 0);
        k.set(java.util.Calendar.MINUTE, 5);
        return k.getTimeInMillis();
    }

    private static int spent(Context c) {
        return prefs(c).getString("hari", "").equals(day()) ? prefs(c).getInt("kali", 0) : 0;
    }

    static String time(long t) {
        return new SimpleDateFormat("EEEE, d MMMM yyyy HH.mm", Kata.locale()).format(new Date(t));
    }

    @Override
    public boolean onStartJob(JobParameters p) {
        if (p.getJobId() == Renungan.JOB) return Renungan.start(this, p);
        JSONObject due = null;
        synchronized (LOCK) {
            if (!on(this) || AsistenSetelan.gemma(this) || !AsistenSetelan.ready(this) || spent(this) >= DAILY) return done();
            JSONArray a = all(this), left = new JSONArray();
            long now = System.currentTimeMillis();
            try {
                for (int i = 0; i < a.length(); i++) {
                    JSONObject o = a.getJSONObject(i);
                    if (due != null || o.getLong("kapan") > now) {
                        left.put(o);
                        continue;
                    }
                    due = o;
                    // Dicatat sebelum dikerjakan: yang membuat aplikasi mati tidak diulang terus-menerus.
                    if (o.getInt("ulang") > 0) left.put(new JSONObject(o.toString()).put("kapan", now + Math.max(APART, o.getInt("ulang")) * 60000L));
                }
            } catch (JSONException e) {
                Log.w("Voriella", "voriella: jadwal", e);
                save(this, new JSONArray());
                return done();
            }
            if (due == null) return done();
            save(this, left);
            prefs(this).edit().putString("hari", day()).putInt("kali", spent(this) + 1).commit();
        }
        running = true;
        JSONObject o = due;
        new Thread(() -> {
            String wrong;
            AsistenDiri self = AsistenDiri.get(this);
            try {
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
                AsistenPercakapan a = agent = self.installed()
                        ? self.new Bicara(this, AsistenSetelan.brain(this), self.tools(this, true), "bangun-" + System.currentTimeMillis(), true, new JSONArray(), none)
                        : new AsistenAgen(AsistenSetelan.brain(this), self.tools(this, true), new JSONArray(), none);
                try (Terjaga busy = new Terjaga()) {
                    wrong = a.ask("Kamu terbangun sendiri oleh jadwalmu “" + o.optString("nama") + "”. Pengguna tidak sedang melihat layar, dan jawaban akhirmu tidak dibacanya: "
                            + "pakai alat kabari hanya bila ada yang memang perlu diketahuinya.\n\nPesan yang kamu tinggalkan untuk dirimu:\n" + o.optString("pesan"), time(System.currentTimeMillis()), self.notes());
                }
            } catch (Exception e) {
                wrong = e.toString();
            }
            if (wrong != null) Log.i("Voriella", "voriella: " + wrong);
            agent = null;
            self.sleep();
            new Handler(Looper.getMainLooper()).post(() -> {
                running = false;
                jobFinished(p, false);
                new Handler(Looper.getMainLooper()).postDelayed(() -> arm(getApplicationContext()), 2000);
            });
        }, "voriella-bangun").start();
        return true;
    }

    private boolean done() {
        new Handler(Looper.getMainLooper()).postDelayed(() -> arm(getApplicationContext()), 2000);
        return false;
    }

    @Override
    public boolean onStopJob(JobParameters p) {
        if (p.getJobId() == Renungan.JOB) {
            Renungan.stop();
            return false;
        }
        AsistenPercakapan a = agent;
        if (a != null) a.stop();
        return false;
    }

    /** Pekerjaannya berhenti di kartu izin sementara aplikasinya ditinggal. false: pengguna tidak mengizinkan pemberitahuan. */
    static boolean waits(Context c, String what, Intent open) {
        NotificationManager m = c.getSystemService(NotificationManager.class);
        m.createNotificationChannel(new NotificationChannel("izin", Kata.t("Menunggu izinmu"), NotificationManager.IMPORTANCE_HIGH));
        if (!m.areNotificationsEnabled()) return false;
        m.notify("izin", 1, new Notification.Builder(c, "izin").setSmallIcon(R.drawable.asisten_mikrofon).setContentTitle(Kata.f("{0} menunggu izinmu", AsistenAgen.NAME)).setContentText(what)
                .setStyle(new Notification.BigTextStyle().bigText(what)).setAutoCancel(true).setOnlyAlertOnce(true)
                .setContentIntent(PendingIntent.getActivity(c, 3, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE)).build());
        return true;
    }

    static void waited(Context c) {
        c.getSystemService(NotificationManager.class).cancel("izin", 1);
    }

    private static void notify(Context c, String what) throws JSONException {
        synchronized (LOCK) {
            JSONArray a = new JSONArray(prefs(c).getString("pesan", "[]"));
            if (a.length() < MOST) a.put(new JSONObject().put("kapan", System.currentTimeMillis()).put("isi", what));
            prefs(c).edit().putString("pesan", a.toString()).commit();
        }
        NotificationManager m = c.getSystemService(NotificationManager.class);
        m.createNotificationChannel(new NotificationChannel(CHANNEL, AsistenAgen.NAME, NotificationManager.IMPORTANCE_DEFAULT));
        m.notify(CHANNEL, 1, new Notification.Builder(c, CHANNEL).setSmallIcon(R.drawable.asisten_mikrofon).setContentTitle(AsistenAgen.NAME).setContentText(what)
                .setStyle(new Notification.BigTextStyle().bigText(what)).setAutoCancel(true)
                .setContentIntent(PendingIntent.getActivity(c, 0, AsistenActivity.of(c, ""), PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE)).build());
    }

    static void tools(Context c, List<AsistenAgen.Alat> l, boolean alone) {
        l.add(new AsistenAgen.Alat("jadwal_buat", "Bangunkan dirimu sendiri nanti untuk mengerjakan sesuatu: mengecek, mengingatkan pengguna, atau merapikan ingatan. Jadwal bernama sama diganti. "
                + "Tiap bangun memakai API yang dibayar pengguna: paling banyak " + DAILY + " kali sehari, jadi pakai seperlunya. Android bisa menundanya, jadi untuk yang harus tepat waktu pakai pasang_alarm.",
                "nama", "string", "Nama pendek", "menit_lagi", "integer", "Berapa menit lagi, 1 sampai 525600", "ulang_menit", "integer", "0 untuk sekali saja, atau jarak ulangnya, sedikitnya " + APART,
                "pesan", "string", "Pesan untuk dirimu nanti. Percakapan ini tidak akan terlihat, jadi tulis lengkap") {
            @Override
            String doing(JSONObject in) {
                return Kata.f("Menjadwalkan “{0}”", in.optString("nama"));
            }

            @Override
            String run(JSONObject in) throws Exception {
                int after = in.getInt("menit_lagi"), again = in.getInt("ulang_menit");
                String name = in.getString("nama").trim();
                if (name.isEmpty() || name.length() > 60) throw new IllegalArgumentException("Nama harus 1 sampai 60 huruf.");
                if (in.getString("pesan").length() > 4000) throw new IllegalArgumentException("Pesan terlalu panjang: paling banyak 4000 huruf.");
                if (after < 1 || after > 525600) throw new IllegalArgumentException("Isian menit_lagi harus 1 sampai 525600.");
                if (again != 0 && (again < APART || again > 525600)) throw new IllegalArgumentException("Isian ulang_menit harus 0, atau " + APART + " sampai 525600.");
                if (!on(c)) throw new IllegalStateException("Pengguna mematikan bangun sendiri di setelan.");
                long at = System.currentTimeMillis() + after * 60000L;
                synchronized (LOCK) {
                    JSONArray a = without(c, name);
                    if (a.length() >= MOST) throw new IllegalStateException("Sudah ada " + MOST + " jadwal. Hapus yang tidak perlu.");
                    save(c, a.put(new JSONObject().put("nama", name).put("pesan", in.getString("pesan")).put("kapan", at).put("ulang", again)));
                }
                arm(c);
                return "Terjadwal: " + time(at) + (again == 0 ? ", sekali." : ", lalu tiap " + again + " menit.");
            }
        });
        l.add(new AsistenAgen.Alat("jadwal_lihat", "Lihat jadwal bangunmu.") {
            @Override
            String doing(JSONObject in) {
                return Kata.t("Melihat jadwalnya");
            }

            @Override
            String run(JSONObject in) {
                return list(c) + "\nHari ini sudah bangun " + spent(c) + " dari " + DAILY + " kali.";
            }
        });
        l.add(new AsistenAgen.Alat("jadwal_hapus", "Hapus satu jadwal bangunmu.", "nama", "string", "Namanya") {
            @Override
            String doing(JSONObject in) {
                return Kata.f("Menghapus jadwal “{0}”", in.optString("nama"));
            }

            @Override
            String run(JSONObject in) throws Exception {
                synchronized (LOCK) {
                    JSONArray a = without(c, in.getString("nama").trim());
                    if (a.length() == all(c).length()) throw new IllegalArgumentException("Tidak ada jadwal bernama itu.");
                    save(c, a);
                }
                arm(c);
                return "Dihapus.";
            }
        });
        if (alone) l.add(new AsistenAgen.Alat("kabari", "Kirim notifikasi ke pengguna.", "pesan", "string", "Isinya, singkat dan jelas") {
            private int sent;

            @Override
            String doing(JSONObject in) {
                return Kata.t("Mengabari");
            }

            @Override
            String run(JSONObject in) throws Exception {
                if (++sent > 2) throw new IllegalStateException("Cukup dua notifikasi setiap bangun.");
                String s = in.getString("pesan").trim();
                AsistenJadwal.notify(c, s.substring(0, Math.min(1000, s.length())));
                return "Terkirim.";
            }
        });
    }

    private static JSONArray without(Context c, String name) throws JSONException {
        JSONArray a = all(c), l = new JSONArray();
        for (int i = 0; i < a.length(); i++) if (!a.getJSONObject(i).getString("nama").equalsIgnoreCase(name)) l.put(a.getJSONObject(i));
        return l;
    }

    static boolean any(Context c) {
        return on(c) && all(c).length() > 0;
    }

    static int count(Context c) {
        return all(c).length();
    }

    static String list(Context c) {
        JSONArray a = all(c);
        if (a.length() == 0) return Kata.t("Belum ada jadwal.");
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            b.append(i == 0 ? "" : "\n\n").append(o.optString("nama")).append(": ").append(time(o.optLong("kapan"))).append(o.optInt("ulang") > 0 ? Kata.f(", tiap {0} menit", o.optInt("ulang")) : Kata.t(", sekali")).append('\n').append(o.optString("pesan"));
        }
        return b.toString();
    }
}
