package id.voriella.voriella;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.SearchManager;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.os.BatteryManager;
import android.os.Handler;
import android.os.Looper;
import android.provider.AlarmClock;
import android.provider.CalendarContract;
import android.text.format.Formatter;

import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.BooleanSupplier;

/** Yang bisa dilakukan asisten. run() berjalan di luar thread utama. */
final class AsistenAlat {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private final Activity a;
    private final BooleanSupplier seen;

    private AsistenAlat(Activity a, BooleanSupplier seen) {
        this.a = a;
        this.seen = seen;
    }

    /** seen: layar asisten ada di depan. Android diam-diam menahan aplikasi yang membuka sesuatu dari belakang. */
    static List<AsistenAgen.Alat> all(Activity a, BooleanSupplier seen) {
        List<AsistenAgen.Alat> l = new AsistenAlat(a, seen).list();
        l.addAll(AsistenDiri.get(a).tools(a.getApplicationContext(), false));
        return l;
    }

    /** Untuk Gemma: sedikit, dengan isian yang cukup disalin dari kata pengguna. */
    static List<AsistenAgen.Alat> few(Activity a, BooleanSupplier seen) {
        AsistenAlat me = new AsistenAlat(a, seen);
        List<AsistenAgen.Alat> l = new ArrayList<>();
        AsistenAgen.Alat alarm = null, timer = null;
        for (AsistenAgen.Alat t : me.list()) {
            if (t.name.equals("pasang_alarm")) alarm = t;
            else if (t.name.equals("pasang_timer")) timer = t;
            else if (t.name.equals("buka_aplikasi") || t.name.equals("cari_di_internet") || t.name.equals("keadaan")) l.add(t);
        }
        AsistenAgen.Alat clock = alarm, count = timer;
        l.add(new Kata2("pasang_alarm", "Pasang alarm jam.", clock, "kapan", "string", "Jamnya, disalin persis dari kata pengguna, misalnya: jam setengah 8 malam", "?label", "string", "Nama alarm") {
            @Override
            JSONObject real(JSONObject in) throws Exception {
                LocalDateTime t = WaktuKata.when(in.getString("kapan"), LocalDateTime.now());
                if (t == null) throw new IllegalArgumentException("Jamnya belum jelas. Tanyakan jam berapa.");
                if (t.isAfter(LocalDateTime.now().plusDays(1))) throw new IllegalArgumentException("Alarm hanya untuk 24 jam ke depan. Pakai alat ingatkan.");
                return new JSONObject().put("jam", t.getHour()).put("menit", t.getMinute()).put("label", in.optString("label"));
            }
        });
        l.add(new Kata2("pasang_timer", "Hitung mundur: kabari pengguna sesudah sekian lama.", count, "lama", "string", "Lamanya, disalin persis dari kata pengguna, misalnya: 2 jam setengah") {
            @Override
            JSONObject real(JSONObject in) throws Exception {
                int s = WaktuKata.span(in.getString("lama"));
                if (s < 1 || s > 86400) throw new IllegalArgumentException("Lamanya belum jelas. Tanyakan berapa lama.");
                return new JSONObject().put("detik", s);
            }
        });
        l.add(me.remind(clock));
        l.add(new AsistenAgen.Alat("catat", "Simpan hal tentang pengguna supaya diingat seterusnya.", "isi", "string", "Satu kalimat") {
            @Override
            String doing(JSONObject in) {
                return Kata.t("Mencatat");
            }

            @Override
            String run(JSONObject in) throws Exception {
                AsistenDiri d = AsistenDiri.get(a);
                if (!d.installed()) throw new IOException("Ruang kerjanya belum disiapkan, jadi belum ada tempat mencatat. Katakan itu ke pengguna.");
                String old = d.read("/" + AsistenDiri.NOTES[1], 100000);
                if (old == null) old = "";
                if (old.length() > 90000) throw new IOException("Catatannya sudah penuh.");
                d.write(AsistenDiri.NOTES[1], old + (old.isEmpty() || old.endsWith("\n") ? "" : "\n") + "- " + in.getString("isi").replace('\n', ' ').trim() + "\n");
                return "Tersimpan.";
            }
        });
        l.add(new AsistenAgen.Alat("hitung", "Hitung rumus angka dengan tepat.", "rumus", "string", "Misalnya 12*3500. Harga sesudah diskon 20% dari 50000: 50000*(1-20/100)") {
            @Override
            String doing(JSONObject in) {
                return Kata.t("Menghitung");
            }

            @Override
            String run(JSONObject in) throws Exception {
                java.text.NumberFormat f = java.text.NumberFormat.getInstance(Kata.locale());
                f.setMaximumFractionDigits(6);
                return f.format(WaktuKata.count(in.getString("rumus")));
            }
        });
        return l;
    }

    /** Alat yang isiannya kata pengguna, dikerjakan alat lain yang isiannya angka. */
    private abstract static class Kata2 extends AsistenAgen.Alat {
        private final AsistenAgen.Alat to;

        Kata2(String name, String about, AsistenAgen.Alat to, String... fields) {
            super(name, about, fields);
            this.to = to;
        }

        abstract JSONObject real(JSONObject in) throws Exception;

        @Override
        String asks(JSONObject in) throws Exception {
            return to.asks(real(in));
        }

        @Override
        String verb(JSONObject in) {
            return to.verb(in);
        }

        @Override
        String doing(JSONObject in) {
            return to.doing(in);
        }

        @Override
        String run(JSONObject in) throws Exception {
            return to.run(real(in));
        }
    }

    /** Dalam 24 jam: alarm bernama. Sesudah itu: kalender HP, yang disimpan pengguna sendiri. */
    private AsistenAgen.Alat remind(AsistenAgen.Alat clock) {
        return new AsistenAgen.Alat("ingatkan", "Ingatkan pengguna tentang sesuatu pada waktu tertentu.", "kapan", "string",
                "Hari dan jamnya, disalin persis dari kata pengguna, misalnya: kamis depan jam 3 sore", "pesan", "string", "Yang diingatkan") {
            private LocalDateTime at(JSONObject in) throws Exception {
                LocalDateTime t = WaktuKata.when(in.getString("kapan"), LocalDateTime.now());
                if (t == null) throw new IllegalArgumentException("Waktunya belum jelas. Tanyakan hari dan jamnya.");
                return t;
            }

            private boolean near(LocalDateTime t) {
                return t.isBefore(LocalDateTime.now().plusHours(23));
            }

            private JSONObject alarm(LocalDateTime t, JSONObject in) throws Exception {
                return new JSONObject().put("jam", t.getHour()).put("menit", t.getMinute()).put("label", in.getString("pesan"));
            }

            @Override
            String asks(JSONObject in) throws Exception {
                LocalDateTime t = at(in);
                return near(t) ? clock.asks(alarm(t, in)) : Kata.f("Tulis di kalender untuk {0}?\n\n{1}", t.format(DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy HH.mm", Kata.locale())), in.getString("pesan"));
            }

            @Override
            String verb(JSONObject in) {
                return "Pasang";
            }

            @Override
            String doing(JSONObject in) {
                return Kata.t("Memasang pengingat");
            }

            @Override
            String run(JSONObject in) throws Exception {
                LocalDateTime t = at(in);
                if (near(t)) return clock.run(alarm(t, in));
                long ms = t.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
                return open(new Intent(Intent.ACTION_INSERT, CalendarContract.Events.CONTENT_URI).putExtra(CalendarContract.Events.TITLE, in.getString("pesan"))
                        .putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, ms).putExtra(CalendarContract.EXTRA_EVENT_END_TIME, ms + 30 * 60_000),
                        "Kalender dibuka dengan isian untuk " + t.format(DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy HH.mm", new java.util.Locale("id"))) + ". Pengguna perlu mengetuk Simpan di sana.");
            }
        };
    }

    private static <T> T onMain(Callable<T> c) throws Exception {
        FutureTask<T> f = new FutureTask<>(c);
        MAIN.post(f);
        try {
            return f.get(20, TimeUnit.SECONDS);
        } catch (ExecutionException e) {
            throw e.getCause() instanceof Exception ? (Exception) e.getCause() : e;
        } catch (TimeoutException e) {
            f.cancel(false);
            throw new IOException("Android tidak menanggapi.");
        }
    }

    private String open(Intent i, String done) throws Exception {
        return onMain(() -> {
            if (!seen.getAsBoolean()) throw new IOException("Layar " + AsistenAgen.NAME + " tidak di depan, jadi Android tidak mengizinkan membuka aplikasi lain.");
            try {
                a.startActivity(i);
            } catch (ActivityNotFoundException e) {
                throw new IOException("Tidak ada aplikasi di HP ini untuk itu.");
            }
            return done;
        });
    }

    private static int number(JSONObject in, String k, int least, int most) throws Exception {
        int n = in.getInt(k);
        if (n < least || n > most) throw new IllegalArgumentException("Isian " + k + " harus " + least + " sampai " + most + ".");
        return n;
    }

    private static String label(JSONObject in) {
        return in.optString("label").isEmpty() ? "" : " “" + in.optString("label") + "”";
    }

    private static String clock(JSONObject in) throws Exception {
        return String.format(java.util.Locale.ROOT, "%02d.%02d", number(in, "jam", 0, 23), number(in, "menit", 0, 59));
    }

    private List<AsistenAgen.Alat> list() {
        List<AsistenAgen.Alat> l = new ArrayList<>();
        l.add(new AsistenAgen.Alat("buka_aplikasi", "Buka aplikasi HP menurut namanya. Bila namanya tidak ada atau cocok dengan beberapa, "
                + "tidak ada yang dibuka dan daftar yang mirip dikembalikan.", "nama", "string", "Nama aplikasi seperti yang terlihat pengguna") {
            @Override
            String doing(JSONObject in) {
                return Kata.f("Membuka {0}", in.optString("nama"));
            }

            @Override
            String run(JSONObject in) throws Exception {
                return openApp(in.getString("nama").trim());
            }
        });
        l.add(new AsistenAgen.Alat("pasang_alarm", "Pasang alarm di aplikasi jam HP. Alarm berbunyi pada jam itu yang berikutnya, paling lama 24 jam lagi.",
                "jam", "integer", "0 sampai 23", "menit", "integer", "0 sampai 59", "?label", "string", "Nama alarm") {
            @Override
            String asks(JSONObject in) throws Exception {
                return Kata.f("Pasang alarm jam {0}{1}?", clock(in), label(in));
            }

            @Override
            String verb(JSONObject in) {
                return "Pasang";
            }

            @Override
            String doing(JSONObject in) {
                return Kata.t("Memasang alarm");
            }

            @Override
            String run(JSONObject in) throws Exception {
                return open(new Intent(AlarmClock.ACTION_SET_ALARM).putExtra(AlarmClock.EXTRA_HOUR, in.getInt("jam")).putExtra(AlarmClock.EXTRA_MINUTES, in.getInt("menit"))
                        .putExtra(AlarmClock.EXTRA_MESSAGE, in.optString("label")).putExtra(AlarmClock.EXTRA_SKIP_UI, true),
                        "Permintaan alarm jam " + clock(in) + " dikirim ke aplikasi jam. Aplikasi jam tidak mengabari hasilnya.");
            }
        });
        l.add(new AsistenAgen.Alat("pasang_timer", "Pasang hitung mundur di aplikasi jam HP.", "detik", "integer", "Lamanya, 1 sampai 86400", "?label", "string", "Nama timer") {
            @Override
            String asks(JSONObject in) throws Exception {
                int s = number(in, "detik", 1, 86400);
                return Kata.f("Pasang timer {0}{1}{2}{3}?", s >= 3600 ? Kata.f(" {0} jam", s / 3600).trim() + " " : "", s % 3600 >= 60 ? Kata.f(" {0} menit", s % 3600 / 60).trim() + " " : "", s % 60 > 0 ? Kata.f(" {0} detik", s % 60).trim() : "", label(in)).replace(" ?", "?").replace("  ", " ");
            }

            @Override
            String verb(JSONObject in) {
                return "Pasang";
            }

            @Override
            String doing(JSONObject in) {
                return Kata.t("Memasang timer");
            }

            @Override
            String run(JSONObject in) throws Exception {
                return open(new Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, in.getInt("detik")).putExtra(AlarmClock.EXTRA_MESSAGE, in.optString("label"))
                        .putExtra(AlarmClock.EXTRA_SKIP_UI, true), "Permintaan timer dikirim ke aplikasi jam. Aplikasi jam tidak mengabari hasilnya.");
            }
        });
        l.add(new AsistenAgen.Alat("cari_di_internet", "Buka pencarian internet di peramban HP untuk pengguna. Hasilnya dilihat pengguna, tidak kembali ke sini.",
                "kata", "string", "Kata pencarian") {
            // Kata pencarian keluar dari HP: pengguna melihatnya dulu, supaya isi berkas tidak bisa diselundupkan lewat sini.
            @Override
            String asks(JSONObject in) throws Exception {
                return Kata.f("Cari di internet?\n\n{0}", in.getString("kata"));
            }

            @Override
            String verb(JSONObject in) {
                return "Cari";
            }

            @Override
            String doing(JSONObject in) {
                return Kata.t("Mencari di internet");
            }

            @Override
            String run(JSONObject in) throws Exception {
                return open(new Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, in.getString("kata")), "Pencarian dibuka di HP.");
            }
        });
        l.add(new AsistenAgen.Alat("keadaan", "Keadaan HP sekarang: baterai, penyimpanan, dan memori.") {
            @Override
            String doing(JSONObject in) {
                return Kata.t("Melihat keadaan HP");
            }

            @Override
            String run(JSONObject in) throws Exception {
                return state();
            }
        });
        l.add(new AsistenLokasi(a));
        l.addAll(Tangan.tools());
        l.add(AsistenWidget.place(a.getApplicationContext(), seen));
        return l;
    }

    private String openApp(String name) throws Exception {
        if (AsistenAplikasi.plain(name).isEmpty()) throw new IllegalArgumentException("Namanya kosong.");
        List<AsistenAplikasi> all = AsistenAplikasi.phone(a);
        int best = 1;
        List<AsistenAplikasi> found = new ArrayList<>();
        for (AsistenAplikasi i : all) {
            int fits = i.fits(name);
            if (fits < best) continue;
            if (fits > best) found.clear();
            best = fits;
            found.add(i);
        }
        if (found.isEmpty()) return "Tidak ada aplikasi bernama itu. Tidak ada yang dibuka.";
        if (found.size() > 1) {
            StringBuilder b = new StringBuilder("Ada beberapa yang cocok, belum ada yang dibuka. Tanyakan yang mana:");
            for (AsistenAplikasi i : found.subList(0, Math.min(12, found.size()))) b.append("\n- ").append(i.name);
            return b.toString();
        }
        AsistenAplikasi i = found.get(0);
        return onMain(() -> {
            if (!seen.getAsBoolean()) throw new IOException("Layar " + AsistenAgen.NAME + " tidak di depan, jadi Android tidak mengizinkan membuka aplikasi lain.");
            i.open(a);
            return i.name + " dibuka.";
        });
    }

    private String state() {
        BatteryManager b = a.getSystemService(BatteryManager.class);
        ActivityManager.MemoryInfo m = new ActivityManager.MemoryInfo();
        a.getSystemService(ActivityManager.class).getMemoryInfo(m);
        File f = a.getFilesDir();
        return "Baterai " + b.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) + "%" + (b.isCharging() ? ", sedang diisi" : "")
                + "\nPenyimpanan tersisa " + Formatter.formatShortFileSize(a, f.getUsableSpace()) + " dari " + Formatter.formatShortFileSize(a, f.getTotalSpace())
                + "\nMemori tersedia " + Formatter.formatShortFileSize(a, m.availMem) + " dari " + Formatter.formatShortFileSize(a, m.totalMem);
    }
}
