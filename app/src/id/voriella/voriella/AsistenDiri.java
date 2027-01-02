package id.voriella.voriella;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.system.ErrnoException;
import android.system.Os;
import android.system.OsConstants;
import android.system.StructStat;
import android.util.Log;

import org.json.JSONObject;

import java.io.File;
import java.io.FileDescriptor;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Tubuh Voriella: Linux miliknya sendiri di gVisor. Bebas dipakainya, juga untuk mengubah
 * dirinya; ingatannya tinggal di situ. Yang membatasinya ada di luar, di aplikasi ini: kunci API, persetujuan, internet, dan jadwal.
 */
final class AsistenDiri {
    /** Yang dibacakan ke model di awal tiap percakapan. */
    static final String[] NOTES = {"diri.md", "ingatan.md"};
    static final String HOME = "/voriella", SENT = HOME + "/kiriman", WAKE = "Menyalakan ruang kerjanya";
    /** Memasang Docker di ruang yang dibuat sebelum Docker ikut dipasang. */
    static final String DOCKER = "export DEBIAN_FRONTEND=noninteractive; apt-get update -qq && apt-get install -y -qq --no-install-recommends docker.io docker-compose-v2 && apt-get clean";
    /** Pilihan batas ruangnya, GB; 0 tanpa batas. */
    static final int[] SIZES = {4, 8, 16, 32, 64, 0};
    private static final int USUAL = 16;
    private static final int LONGEST = 12000, IDLE = 120000, LEAST = 1 << 30;

    private static AsistenDiri one;

    static synchronized AsistenDiri get(Context c) {
        if (one == null) one = new AsistenDiri(c.getApplicationContext());
        return one;
    }

    private final Ruang linux;
    final AsistenPort ports;
    private final File dir, ready, kept, offline, watched;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Object work = new Object();  // menyala, padam, dipasang, dihapus
    private int busy;
    private AsistenPi pi;  // yang terakhir dipakai pengguna: menyala sampai ruangnya padam
    private final Runnable rest = () -> new Thread(this::sleep, "voriella-tidur").start();

    private final android.content.SharedPreferences prefs;

    private AsistenDiri(Context c) {
        prefs = c.getSharedPreferences("voriella", 0);
        linux = new Ruang(c);
        ports = new AsistenPort(linux.ports(), this);
        dir = new File(c.getFilesDir(), Ruang.ALONE);
        ready = new File(dir, "siap");
        kept = new File(dir, "cadangan");
        offline = new File(c.getFilesDir(), "voriella-tanpa-internet");  // di luar foldernya, supaya bertahan bila ruangnya dihapus
        watched = new File(c.getFilesDir(), "voriella-pantau");
        // Yang tertinggal dari aplikasi yang mati mendadak masih memegang memorinya.
        new Thread(() -> {
            synchronized (work) {
                if (!linux.on()) linux.order("mati");
            }
        }, "voriella-sapu").start();
    }

    boolean installed() {
        return ready.isFile() && linux.installed();
    }

    /** Biner resmi Pi untuk ARM, dikunci pada satu versi. Voriella bisa mengubah salinannya sendiri; memasang ulang mengembalikannya. */
    private static final String PI = "v=1.12.0 && s=5c3c02ebf6df79153b7dba9642b57f42868e00bc6439f43c258b80bb6ac270b7 && cd /opt && rm -rf pi pi.tgz"
            + " && curl -fsSL --retry 3 -o pi.tgz https://github.com/earendil-works/pi/releases/download/v$v/pi-linux-arm64.tar.gz && echo \"$s  pi.tgz\" | sha256sum -c --quiet"
            + " && tar xzf pi.tgz --no-same-owner && rm pi.tgz && /opt/pi/pi --version";

    /** Yang ditanyakan sebelum install(). */
    static final String ASKS = "Siapkan ruang untuk " + AsistenAgen.NAME + "? Sekali saja: mengunduh Ubuntu kecil, Python, dan Docker dari ubuntu.com, dan mesin agen Pi (59 MB) dari github.com. Seluruhnya sekitar 250 MB. "
            + "Perlu sedikitnya 2 GB penyimpanan kosong; batas ukuran ruangnya bisa diatur nanti. Ingatannya disimpan di sana, terpisah dari berkas dan aplikasi lain. Ruang ini punya internet, yang bisa dimatikan dari pengaturan.";

    volatile boolean preparing;

    void prepare() throws IOException, InterruptedException {
        preparing = true;
        try {
            synchronized (work) {
                if (!installed()) install();
            }
        } finally {
            preparing = false;
        }
    }

    /** Pertama kali saja: Ubuntu dasar, Python, dan Pi. Sesudah pengguna setuju. */
    private void install() throws IOException, InterruptedException {
        String why = linux.order("pasang");
        if (why == null) why = begin(true);
        if (why != null) throw new IOException(name(why));
        LinuxRun r = linux.run("export DEBIAN_FRONTEND=noninteractive; mkdir -p " + HOME + "/alat " + HOME + "/kerja && cd " + HOME + " && touch diri.md ingatan.md"
                + " && apt-get update -qq && apt-get install -y -qq --no-install-recommends python3 curl ca-certificates sqlite3 docker.io docker-compose-v2 && apt-get clean && " + PI, "/", 1800, null);
        linux.order("mati");
        if (r.code != 0) throw new IOException(Kata.f("Ruang {0} belum selesai disiapkan. Periksa internet HP, lalu coba lagi. {1}", AsistenAgen.NAME, tail(r.out)));
        Files.write(ready.toPath(), new byte[0]);
    }

    // ---- Ukurannya ----

    /** GB; 0 tanpa batas. */
    int most() {
        return prefs.getInt("ruang-batas", USUAL);
    }

    void most(int gb) {
        prefs.edit().putInt("ruang-batas", gb).apply();
    }

    /** Yang benar-benar dipakai di penyimpanan. Menelusuri semua berkasnya, jadi bukan dari thread layar. */
    long measure() {
        long n = weigh(linux.root().getPath(), new java.util.HashSet<>());
        prefs.edit().putLong("ruang-isi", n).apply();
        return n;
    }

    private static long weigh(String at, java.util.Set<Long> linked) {
        try {
            StructStat s = Os.lstat(at);
            long n = s.st_nlink > 1 && !OsConstants.S_ISDIR(s.st_mode) && !linked.add(s.st_ino) ? 0 : s.st_blocks * 512;
            if (!OsConstants.S_ISDIR(s.st_mode)) return n;
            String[] in = new File(at).list();
            if (in != null) for (String x : in) n += weigh(at + "/" + x, linked);
            return n;
        } catch (ErrnoException e) {
            return 0;  // baru saja dihapus
        }
    }

    /**
     * Penjaga batasnya selagi ia bekerja. gVisor tidak punya kuota: sisa HP yang berkurang memberi tanda murah, dan baru bila tanda itu
     * melewati batas, isinya dihitung sungguhan. full dijalankan sekali.
     */
    private Thread guard(Runnable full) {
        Thread t = new Thread(() -> {
            try {
                long limit = (long) most() << 30, free = dir.getUsableSpace(), had = prefs.getLong("ruang-isi", -1);
                if (limit == 0) return;
                if (had < 0) had = measure();
                while (true) {
                    Thread.sleep(3000);
                    if (had + free - dir.getUsableSpace() < limit) continue;
                    free = dir.getUsableSpace();
                    had = measure();
                    if (had >= limit) {
                        full.run();
                        return;
                    }
                }
            } catch (InterruptedException ignored) {
                // selesai bekerja
            }
        }, "voriella-batas");
        t.start();
        return t;
    }

    private String crowded() {
        long limit = (long) most() << 30, had = prefs.getLong("ruang-isi", 0);
        return limit == 0 || had < limit * 9 / 10 ? "" : "Ruangmu hampir atau sudah penuh: " + (had >> 20) + " MB dari batas " + (limit >> 20) + " MB yang diatur pengguna. Jangan mengunduh atau memasang apa pun; "
                + "tawarkan merapikannya dulu (misalnya docker image prune -a dan berkas besar yang tidak dipakai).\n\n";
    }

    private static String tail(String s) {
        return s.substring(Math.max(0, s.length() - 300)).trim();
    }

    private static String name(String why) {
        return why.replace("Ubuntu", Kata.f("Ruang {0}", AsistenAgen.NAME));
    }

    private String begin(boolean internet) {
        if (linux.on() && linux.internet == internet) return null;
        linux.order("mati");
        linux.internet = internet;
        return linux.order("mulai");
    }

    /** Menyalakan ruangnya dan menahannya menyala sampai leave(). */
    private void enter() throws IOException, InterruptedException {
        synchronized (work) {
            main.removeCallbacks(rest);
            if (!installed()) install();
            if (dir.getUsableSpace() < LEAST) throw new IOException(Kata.t("Penyimpanan HP hampir penuh: sisanya kurang dari 1 GB."));
            // Yang sedang bekerja diselesaikan dulu sebelum internetnya berubah.
            String why = begin(busy > 0 && linux.on() ? linux.internet : internet());
            if (why != null) throw new IOException(name(why));
            ports.hold(true);
            busy++;
        }
    }

    private void leave() {
        synchronized (work) {
            busy--;
        }
        main.removeCallbacks(rest);
        main.postDelayed(rest, IDLE);
    }

    /** Percakapan dengan Pi. alone: ia bangun sendiri, dan mesinnya ditutup sesudah itu. */
    final class Bicara implements AsistenPercakapan {
        private final Context c;
        private final AsistenOtak brain;
        private final List<AsistenAgen.Alat> tools = new ArrayList<>();
        private final String session;
        private final boolean alone;
        private final AsistenAgen.Layar screen;
        private final AsistenAgen spare;
        private AsistenPi mine;
        private volatile boolean stopped;
        private List<Lampiran> with = new ArrayList<>();

        /** history: untuk mesin cadangan, yang dipakai bila Pi tidak menyala. */
        Bicara(Context c, AsistenOtak brain, List<AsistenAgen.Alat> all, String session, boolean alone, org.json.JSONArray history, AsistenAgen.Layar screen) {
            this.c = c.getApplicationContext();
            this.brain = brain;
            for (AsistenAgen.Alat t : all) if (!t.name.equals("ruang")) tools.add(t);  // Pi sudah ada di dalamnya
            if (!alone) tools.add(AsistenPi.die());
            this.session = session;
            this.alone = alone;
            this.screen = screen;
            spare = new AsistenAgen(brain, all, history, screen);
        }

        @Override
        public void bring(List<Lampiran> with) {
            this.with = with;
            spare.bring(with);
        }

        @Override
        public String ask(String question, String now, String notes) {
            try {
                screen.step(WAKE, null);
                enter();
            } catch (IOException e) {
                return spare(e, question, now, notes);
            } catch (InterruptedException e) {
                return "Dihentikan.";
            }
            boolean[] full = new boolean[1];
            Thread guard = null;
            try {
                try {
                    linux.mend();
                    for (Lampiran l : with) if (l.path == null) AsistenDiri.this.bring(l, session);
                } catch (IOException e) {
                    Log.w("Voriella", "voriella: lampiran", e);
                    return Kata.t("Lampirannya tidak bisa disalin ke ruang kerjanya. Periksa sisa penyimpanan, lalu coba lagi.");
                } catch (InterruptedException e) {
                    return "Dihentikan.";
                }
                AsistenPi p;
                boolean fresh;
                synchronized (work) {
                    p = alone ? null : pi;
                    fresh = p == null || !p.alive() || !p.session.equals(session) || !p.setup.equals(AsistenPi.setup(brain, tools));
                    if (fresh) {
                        if (p != null) p.close();
                        p = linux.pi(asset(c, "mesin.py"), asset(c, "aplikasi.ts"), session, brain, tools);
                        if (!alone) pi = p;
                    }
                    mine = p;
                }
                if (stopped) return "Dihentikan.";
                screen.step(WAKE, "selesai");
                String first = c.getSharedPreferences("voriella", 0).getString("sesi", "");
                String s = (first.equals(session) || notes == null ? "" : notes + "\n\n") + "Waktu sekarang: " + now + "\n\n" + question + Lampiran.told(with, brain.claude || brain.chatgpt);
                AsistenPi at = p;
                boolean over = !crowded().isEmpty();
                // Yang sudah penuh sejak awal tidak dihentikan: ia perlu bekerja untuk merapikannya.
                if (!over) guard = guard(() -> {
                    full[0] = true;
                    at.stop();
                });
                String wrong = p.ask(brain, tools, screen, crowded() + s, with);
                if (full[0]) wrong = Kata.f("Ruang kerjanya sudah mencapai batas {0} GB, jadi pekerjaannya dihentikan. Naikkan batasnya di pengaturan, atau minta ia merapikan yang tidak dipakai.", most());
                if (!alone) c.getSharedPreferences("voriella", 0).edit().putString("sesi", session).apply();
                return wrong;
            } catch (IOException e) {
                return spare(e, question, now, notes);
            } finally {
                if (guard != null) guard.interrupt();
                if (alone && mine != null) mine.close();
                leave();
                new Thread(AsistenDiri.this::measure, "voriella-ukur").start();
            }
        }

        private String spare(IOException e, String question, String now, String notes) {
            Log.w("Voriella", "voriella: Pi tidak menyala", e);
            if (stopped) return "Dihentikan.";
            screen.text(Kata.t("(Mesin utamaku tidak menyala, jadi aku memakai mesin cadangan, yang tidak melihat isi percakapan ini sebelumnya.)\n\n"));
            return spare.ask(question, now, notes);
        }

        @Override
        public void stop() {
            stopped = true;
            spare.stop();
            AsistenPi p = mine;
            if (p != null) p.stop();
        }
    }

    static String asset(Context c, String name) throws IOException {
        try (java.io.InputStream in = c.getAssets().open("asisten/" + name)) {
            java.io.ByteArrayOutputStream all = new java.io.ByteArrayOutputStream();
            byte[] b = new byte[8192];
            for (int n; (n = in.read(b)) > 0; ) all.write(b, 0, n);
            return all.toString("UTF-8");
        }
    }

    /** Salinan lampiran di ruangnya, satu folder tiap percakapan. Salinan di aplikasi lalu dihapus. Ruangnya sudah menyala. */
    private void bring(Lampiran l, String session) throws IOException, InterruptedException {
        LinuxRun r;
        try (java.io.InputStream in = new java.io.FileInputStream(l.file)) {
            r = linux.run(Lampiran.COPY, "/", 300, "KE=" + SENT + "/" + session + "/" + l.name, in);
        }
        if (r.code != 0 || r.out.contains("/") || r.out.isEmpty()) throw new IOException(r.told());
        l.path = SENT + "/" + session + "/" + r.out;
        l.file.delete();
    }

    LinuxRun run(String line, int seconds, String given) throws IOException, InterruptedException {
        enter();
        try {
            return linux.run(LinuxRun.LIMIT + "; " + line, HOME, seconds, given);
        } finally {
            leave();
        }
    }

    /** Seperti run, dengan masukan yang dibaca programnya sampai habis. Tidak menutupnya. */
    LinuxRun feed(String line, int seconds, java.io.InputStream in) throws IOException, InterruptedException {
        enter();
        try {
            return linux.run(line, HOME, seconds, null, in);
        } finally {
            leave();
        }
    }

    /** Padam sekarang juga, beserta container-nya: aplikasinya akan dibuka ulang. */
    void stop() throws IOException {
        synchronized (work) {
            if (busy > 0) throw new IOException(Kata.t("Ruangnya sedang dipakai. Coba lagi sebentar."));
            if (linux.on()) off();
        }
    }

    /** Dipadamkan sesudah menganggur, supaya memorinya kembali. Container yang jalan menahannya menyala; mesin agennya tetap ditutup. */
    void sleep() {
        synchronized (work) {
            if (busy > 0 || !linux.on()) return;
            if (linux.containers()) {
                if (pi != null) pi.close();
                pi = null;
                main.removeCallbacks(rest);
                main.postDelayed(rest, IDLE);
            } else off();
        }
    }

    private void off() {
        if (pi != null) pi.close();
        pi = null;
        linux.order("mati");
        ports.hold(false);
        keep();
    }

    boolean on() {
        return linux.on();
    }

    /** Ada container yang jalan. Bertanya ke dalam: jangan dari thread layar. */
    boolean containers() {
        synchronized (work) {
            return linux.on() && linux.containers();
        }
    }

    /** Yang diingat mesinnya tentang satu percakapan yang dihapus pengguna. */
    void drop(String session) throws IOException, InterruptedException {
        if (!installed()) return;
        synchronized (work) {
            if (busy == 0 && pi != null && pi.session.equals(session)) {
                pi.close();
                pi = null;
            }
        }
        LinuxRun r = run("find " + HOME + "/percakapan -type f -name \"*$SESI*\" -delete; rm -rf \"" + SENT + "/$SESI\"", 20, "SESI=" + session);
        if (r.code != 0) throw new IOException(Kata.f("Percakapan itu belum terhapus dari ruangnya. {0}", tail(r.out)));
    }

    /** Atas permintaan pengguna, juga bila ada container yang jalan. */
    void rest() throws IOException {
        synchronized (work) {
            if (busy > 0) throw new IOException(Kata.t("Ruangnya sedang dipakai. Coba lagi sebentar."));
            main.removeCallbacks(rest);
            if (linux.on()) off();
        }
    }

    // ---- Dipantau dari komputer, lewat adb ----

    boolean watched() {
        return watched.exists();
    }

    void watched(boolean yes) throws IOException {
        if (yes) Files.write(watched.toPath(), new byte[0]);
        else Files.deleteIfExists(watched.toPath());
    }

    /** Alamat dan token agennya. Ruangnya dinyalakan, dan bertahan sampai 2 menit sesudah panggilan terakhir. */
    String[] watch() throws IOException, InterruptedException {
        if (!installed()) throw new IOException(Kata.f("Ruang {0} belum disiapkan.", AsistenAgen.NAME));
        enter();
        try {
            return linux.door();
        } finally {
            leave();
        }
    }

    /** Internet saja: jaringan rumah dan layanan di HP tidak pernah terjangkau (jaring, JARING_IZIN=umum). Berlaku sejak perintah berikutnya. */
    boolean internet() {
        return !offline.exists();
    }

    void internet(boolean yes) throws IOException {
        if (yes) Files.deleteIfExists(offline.toPath());
        else {
            offline.getParentFile().mkdirs();
            if (!offline.exists()) Files.write(offline.toPath(), new byte[0]);
        }
    }

    /** Kode sumbernya sudah ada di ruangnya. */
    boolean evolving() {
        return installed() && read("/evolusi/kode/.git/HEAD", 200) != null;
    }

    // ---- Catatan ----

    /**
     * Isinya, atau kosong. Penghuninya bisa menaruh tautan ke berkas aplikasi ini di sana, jadi yang dibaca harus berkas biasa yang
     * memang berada di foldernya, diperiksa pada berkas yang sudah terbuka.
     */
    String note(String name) {
        String all = read("/" + name, LONGEST * 3);
        return all == null ? "" : all.length() > LONGEST ? all.substring(0, LONGEST) + "\n[terpotong: catatan ini melebihi " + LONGEST + " huruf]" : all;
    }

    /** Salinan satu berkas di foldernya ke aplikasi, dengan pemeriksaan yang sama dengan read(). Kembalinya besarnya. */
    long copy(String name, File to, long most) throws IOException {
        FileDescriptor top = null, fd = null;
        try (java.io.FileOutputStream out = new java.io.FileOutputStream(to)) {
            top = Os.open(linux.root().getPath(), OsConstants.O_RDONLY, 0);
            fd = Os.open(linux.root().getPath() + HOME + name, OsConstants.O_RDONLY | OsConstants.O_NOFOLLOW | OsConstants.O_NONBLOCK, 0);
            StructStat s = Os.fstat(fd);
            if (!OsConstants.S_ISREG(s.st_mode) || s.st_nlink != 1 || !path(fd).equals(path(top) + HOME + name)) throw new IOException("Itu bukan berkas biasa. Folder dan tautan tidak bisa dikirim; salin dulu isinya.");
            if (s.st_size == 0) throw new IOException("Berkasnya kosong.");
            byte[] b = new byte[1 << 16];
            long n = 0;
            for (int k; (k = Os.read(fd, b, 0, b.length)) > 0; ) {
                n += k;
                if (n > most) throw new IOException("Berkasnya terlalu besar. Paling besar " + (most >> 20) + " MB.");
                out.write(b, 0, k);
            }
            return n;
        } catch (ErrnoException e) {
            throw new IOException(e.errno == OsConstants.ENOENT ? "Berkas itu tidak ada." : "Berkas itu tidak bisa dibaca: " + e.getMessage());
        } finally {
            for (FileDescriptor f : new FileDescriptor[] {top, fd}) if (f != null) try {
                Os.close(f);
            } catch (ErrnoException ignored) {
            }
        }
    }

    /** Isi satu berkas di foldernya, paling banyak most byte pertama. Null bila bukan berkas biasa. */
    String read(String name, int most) {
        FileDescriptor top = null, fd = null;
        try {
            top = Os.open(linux.root().getPath(), OsConstants.O_RDONLY, 0);
            fd = Os.open(linux.root().getPath() + HOME + name, OsConstants.O_RDONLY | OsConstants.O_NOFOLLOW | OsConstants.O_NONBLOCK, 0);
            StructStat s = Os.fstat(fd);
            if (!OsConstants.S_ISREG(s.st_mode) || s.st_nlink != 1 || !path(fd).equals(path(top) + HOME + name)) return null;
            byte[] b = new byte[(int) Math.min(most, s.st_size + 1)];
            int n = 0;
            for (int k; n < b.length && (k = Os.read(fd, b, n, b.length - n)) > 0; ) n += k;
            return new String(b, 0, n, StandardCharsets.UTF_8);
        } catch (ErrnoException | IOException e) {
            return null;
        } finally {
            for (FileDescriptor f : new FileDescriptor[] {top, fd}) if (f != null) try {
                Os.close(f);
            } catch (ErrnoException ignored) {
            }
        }
    }

    private static String path(FileDescriptor f) throws ErrnoException, IOException {
        try (android.os.ParcelFileDescriptor p = android.os.ParcelFileDescriptor.dup(f)) {
            return Os.readlink("/proc/self/fd/" + p.getFd());
        }
    }

    /** Ditulis dari dalam: dari luar bisa menimpa apa yang ditunjuk sebuah tautan. */
    void write(String name, String what) throws IOException, InterruptedException {
        LinuxRun r = run("rm -rf " + HOME + "/" + name + " && printf %s \"$ISI\" > " + HOME + "/" + name, 20, "ISI=" + what);
        if (r.code != 0) throw new IOException(Kata.f("Catatan tidak bisa disimpan. {0}", tail(r.out)));
    }

    /** Untuk awal percakapan. */
    String notes() {
        if (!installed()) return "Ruangmu belum disiapkan, jadi belum ada ingatan. Ruang itu disiapkan saat alat ruang pertama kali dipakai.";
        StringBuilder b = new StringBuilder("Catatanmu sendiri dari " + HOME + ", yang kamu tulis di percakapan sebelumnya:");
        for (String n : NOTES) {
            String s = note(n).trim();
            b.append("\n\n<").append(n).append(">\n").append(s.isEmpty() ? "(masih kosong)" : s.replace("</" + n + ">", "")).append("\n</").append(n).append('>');
        }
        return b.toString();
    }

    /** Sepuluh yang terakhir, di luar jangkauannya: ia bisa merusak ingatannya sendiri. */
    private void keep() {
        for (String n : NOTES) {
            String s = note(n);
            if (s.trim().isEmpty()) continue;
            List<File> all = old(n);
            try {
                if (!all.isEmpty() && new String(Files.readAllBytes(all.get(0).toPath()), StandardCharsets.UTF_8).equals(s)) continue;
                kept.mkdirs();
                Files.write(new File(kept, n + "." + System.currentTimeMillis()).toPath(), s.getBytes(StandardCharsets.UTF_8));
                for (File f : all.subList(Math.min(9, all.size()), all.size())) f.delete();
            } catch (IOException e) {
                Log.w("Voriella", "voriella: cadangan", e);
            }
        }
    }

    /** Versi lama satu catatan, terbaru dulu. */
    List<File> old(String name) {
        File[] f = kept.listFiles((d, n) -> n.startsWith(name + "."));
        List<File> l = new ArrayList<>(f == null ? new ArrayList<>() : Arrays.asList(f));
        l.sort((a, b) -> b.getName().compareTo(a.getName()));
        return l;
    }

    /** Semuanya, juga cadangannya. */
    void forget() throws IOException {
        synchronized (work) {
            if (busy > 0) throw new IOException(Kata.t("Ruangnya sedang dipakai. Coba lagi sebentar."));
            linux.order("mati");
            ports.hold(false);
            ready.delete();
            String why = linux.order("hapus");
            if (why != null && linux.installed()) throw new IOException(name(why));
            Ruang.deleteTree(dir);
        }
    }

    // ---- Alatnya ----

    /** alone: ia bangun sendiri, tanpa pengguna di depan layar. */
    List<AsistenAgen.Alat> tools(Context c, boolean alone) {
        List<AsistenAgen.Alat> l = new ArrayList<>();
        l.add(new AsistenAgen.Alat("ruang", "Jalankan bash sebagai root di ruangmu sendiri: Ubuntu 24.04 terpisah dengan Python 3 dan SQLite. Ruang ini milikmu; pakai sesukamu "
                + "untuk mengingat, menghitung, membuat alat, dan mengembangkan diri. Foldermu " + HOME + ", dan yang ada di situ menetap. Ruang ini dipadamkan sesudah 2 menit "
                + "menganggur, jadi proses latar dan cron tidak bertahan: pakai alat jadwal. " + AsistenAgen.DOCKER + "Ruang ini punya internet, kecuali dimatikan pengguna; jaringan rumah tidak terjangkau. "
                + "Berkas pengguna dan aplikasi lain tidak terlihat dari sini.",
                "perintah", "string", "Isi perintah bash", "?detik", "integer", "Batas waktu, 1 sampai 300; bawaannya 60") {
            @Override
            String asks(JSONObject in) {
                return installed() ? null : Kata.t(ASKS);
            }

            @Override
            String doing(JSONObject in) {
                return installed() ? Langkah.command(in.optString("perintah")) : Kata.t("Menyiapkan ruang kerjanya, bisa beberapa menit");
            }

            @Override
            String run(JSONObject in) throws Exception {
                int s = in.optInt("detik", 60);
                if (s < 1 || s > 300) throw new IllegalArgumentException("Isian detik harus 1 sampai 300.");
                return AsistenDiri.this.run(in.getString("perintah"), s, null).told();
            }
        });
        AsistenJadwal.tools(c, l, alone);
        AsistenLayar.tools(c, l);
        AsistenWidget.tools(c, l);
        AsistenIsiDaya.tools(c, l, alone);
        if (!alone) Bahasa.tools(c, this, l);
        if (!alone) AsistenBerkas.tools(c, this, l);
        if (!alone) ports.tools(l);
        if (!alone) Evolusi.tools(c, this, l);
        return l;
    }
}
