package id.voriella.voriella;

import android.content.Context;
import android.os.Environment;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URL;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.concurrent.TimeUnit;

/**
 * Ruang Voriella: Ubuntu kecil di gVisor. Diminta
 * lewat agen di dalamnya (liblinuxagen.so).
 */
final class Ruang {
    private static final String TAG = "Voriella", BASE = "https://cdimage.ubuntu.com/ubuntu-base/releases/24.04/release/",
            NAME = "ubuntu-base-24.04.5-base-arm64.tar.gz", SHA256 = "a91d5a93010193712d346d761372b7c9db6dfcf093893161c64ca107f05914f2";
    private static final long ROOM = 400L << 20;

    /** What goes wrong in words for the user. */
    static final class Trouble extends IOException {
        Trouble(String why) {
            super(why);
        }
    }

    private final Context ctx;
    private final File dir, root, log;

    // Only with the lock `work`: held while Linux starts, stops, is installed or removed.
    private final Object work = new Object();
    private Process sandbox, net;
    private int port;
    private String token;

    static final String ALONE = "voriella";
    /** From when it starts: whether it reaches the internet, never the local network. */
    volatile boolean internet;

    Ruang(Context ctx) {
        this.ctx = ctx;
        dir = new File(ctx.getFilesDir(), ALONE);
        root = new File(dir, "ubuntu");
        log = new File(dir, "linux.log");
    }

    private static String secret() {
        byte[] b = new byte[24];
        new SecureRandom().nextBytes(b);
        StringBuilder s = new StringBuilder();
        for (byte x : b) s.append(String.format("%02x", x));
        return s.toString();
    }

    private static void tell(OutputStream out, String line) throws IOException {
        out.write((line.replace('\n', ' ') + "\n").getBytes(StandardCharsets.UTF_8));
        out.flush();
    }

    private String answer(String what, OutputStream out) throws IOException {
        synchronized (work) {
            switch (what) {
                case "mulai":
                    if (!root.isDirectory()) return "belum";
                    if (!running()) {
                        tell(out, "k Menyalakan Ubuntu...");
                        start();
                    }
                    return "ok " + port + " " + token;
                case "pasang":
                    if (!root.isDirectory()) install(out);
                    return "ok";
                case "mati":
                    stop();
                    return "ok";
                case "hapus":
                    if (!root.isDirectory()) return "belum";
                    stop();
                    File gone = new File(dir, "ubuntu.hapus");
                    Ruang.deleteTree(gone);
                    if (!root.renameTo(gone)) throw new IOException("rename " + root);
                    Ruang.deleteTree(gone);
                    return "ok";
                default:
                    throw new Trouble("Permintaan tidak dikenal.");
            }
        }
    }

    // ---- For the home screen; none of it on the main thread ----

    boolean on() {
        return running() && token != null;
    }

    boolean installed() {
        return new File(root, "usr/bin/bash").isFile();
    }

    File root() {
        return root;
    }

    /** What it does: "mulai", "pasang", "mati" or "hapus". Null when that went well. */
    String order(String what) {
        try {
            String said = answer(what, new java.io.ByteArrayOutputStream());
            return said.equals("belum") ? Kata.t("Ubuntu belum terpasang.") : null;
        } catch (IOException e) {
            Log.i(TAG, "linux: " + what + ": " + e);
            return e instanceof Trouble ? e.getMessage() : Kata.f("Terjadi galat: {0}", e.getMessage());
        }
    }

    /** The assistant's engine, in a Linux that is on. */
    AsistenPi pi(String relay, String bridge, String session, AsistenOtak brain, java.util.List<AsistenAgen.Alat> tools) throws IOException {
        if (!on()) throw new Trouble(Kata.t("Ubuntu mati."));
        return new AsistenPi(port, token, relay, bridge, session, brain, tools);
    }

    LinuxRun run(String line, String folder, int seconds, String given) throws IOException, InterruptedException {
        return run(line, folder, seconds, given, null);
    }

    LinuxRun run(String line, String folder, int seconds, String given, java.io.InputStream feed) throws IOException, InterruptedException {
        if (!on()) throw new Trouble(Kata.t("Ubuntu mati."));
        return LinuxRun.run(port, token, line, folder, seconds, given, feed, this::running);
    }

    /** Selagi menyala: program yang baru dipasang bisa memutus internetnya. */
    void mend() throws IOException, InterruptedException {
        if (on() && LinuxRun.lost(root)) run("rm -f /etc/resolv.conf && printf '" + LinuxRun.NAMES.replace("\n", "\\n") + "' > /etc/resolv.conf", "/", 15, null);
    }

    /** Port lain yang boleh dibuka di HP (AsistenPort). Di luar root, jadi tidak terjangkau dari dalam. */
    File ports() {
        return new File(dir, "port-hp");
    }

    /** Alamat dan token agennya, untuk Pantau. */
    String[] door() {
        return new String[] {"" + port, token};
    }

    /** Ada container yang jalan, atau Docker sedang dinyalakan. Bertanya tidak menyalakan Docker. */
    boolean containers() {
        if (!on()) return false;
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress(InetAddress.getByAddress(new byte[] {127, 0, 0, 1}), port), 2000);
            s.setSoTimeout(6000);
            byte[] all = (token + "\0keadaan").getBytes(StandardCharsets.UTF_8);
            s.getOutputStream().write(ByteBuffer.allocate(4 + all.length).order(ByteOrder.LITTLE_ENDIAN).putInt(all.length).put(all).array());
            java.io.DataInputStream in = new java.io.DataInputStream(s.getInputStream());
            int kind = in.readByte(), n = Integer.reverseBytes(in.readInt());
            if (kind != 1 || n < 0 || n > 1 << 20) return false;
            byte[] b = new byte[n];
            in.readFully(b);
            org.json.JSONObject o = new org.json.JSONObject(new String(b, StandardCharsets.UTF_8));
            if (o.optString("docker").equals("memulai")) return true;
            org.json.JSONArray l = o.getJSONArray("wadah");
            for (int i = 0; i < l.length(); i++) if (l.getJSONObject(i).optBoolean("jalan")) return true;
        } catch (IOException | org.json.JSONException e) {
            Log.i(TAG, "linux: keadaan: " + e);
        }
        return false;
    }

    private boolean running() {
        Process p = sandbox;
        return p != null && p.isAlive();
    }

    // ---- Installing ----

    private void install(OutputStream out) throws IOException {
        if (dir.getParentFile().getUsableSpace() < ROOM) throw new Trouble(Kata.t("Ruang penyimpanan HP kurang: butuh 400 MB kosong."));
        dir.mkdirs();
        File pack = new File(dir, "ubuntu.tar.gz"), made = new File(dir, "ubuntu.new");
        try {
            Ruang.deleteTree(made);
            tell(out, "k Mengunduh Ubuntu 24.04...");
            if (!download(BASE + NAME, SHA256, pack, out)) {
                // Ubuntu has a newer one in its place: its own list says which, over HTTPS.
                String name = null, sum = null;
                HttpURLConnection c = connect(BASE + "SHA256SUMS");
                try (BufferedReader in = new BufferedReader(new InputStreamReader(c.getInputStream(), StandardCharsets.US_ASCII))) {
                    for (String l; (l = in.readLine()) != null; )
                        if (l.matches("[0-9a-f]{64} [ *]ubuntu-base-24\\.04\\.[0-9]+-base-arm64\\.tar\\.gz")) {
                            sum = l.substring(0, 64);
                            name = l.substring(66);
                        }
                } finally {
                    c.disconnect();
                }
                if (name == null || !download(BASE + name, sum, pack, out)) throw new Trouble(Kata.t("Ubuntu 24.04 tidak ditemukan di ubuntu.com."));
            }
            tell(out, "k Memasang Ubuntu...");
            if (!made.mkdirs()) throw new IOException("mkdir " + made);
            Process tar = new ProcessBuilder(ctx.getApplicationInfo().nativeLibraryDir + "/liblinuxagen.so", "bongkar", pack.getPath(), made.getPath())
                    .redirectErrorStream(true).redirectOutput(log).start();
            tar.getOutputStream().close();
            int code = wait(tar);
            if (code != 0 || !new File(made, "usr/bin/bash").isFile() || !new File(made, "usr/bin/perl").isFile())
                throw new Trouble(Kata.f("Ubuntu tidak bisa dibongkar ({0}): {1}", code, tail()));
            write(new File(made, "etc/resolv.conf"), LinuxRun.NAMES);
            write(new File(made, "etc/hostname"), ALONE + "\n");
            write(new File(made, "etc/hosts"), "127.0.0.1 localhost " + ALONE + "\n");
            if (!made.renameTo(root)) throw new IOException("rename " + made);
        } catch (java.net.UnknownHostException | java.net.SocketException | java.net.SocketTimeoutException | javax.net.ssl.SSLException e) {
            Log.i(TAG, "linux: download: " + e);
            throw new Trouble(Kata.t("Unduhan Ubuntu gagal. Periksa internet HP, lalu coba lagi."));
        } finally {
            pack.delete();
            Ruang.deleteTree(made);
        }
    }

    private static int wait(Process p) throws IOException {
        try {
            return p.waitFor();
        } catch (InterruptedException e) {
            p.destroy();
            throw new IOException(e);
        }
    }

    private static void write(File f, String what) throws IOException {
        Files.deleteIfExists(f.toPath());
        Files.write(f.toPath(), what.getBytes(StandardCharsets.UTF_8));
        if (!f.setReadable(true, false)) throw new IOException("chmod " + f);  // apt reads them as a user of its own
    }

    private static HttpURLConnection connect(String url) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        c.setConnectTimeout(15000);
        c.setReadTimeout(30000);
        return c;
    }

    /** False if there is no such file any more. */
    private static boolean download(String url, String sum, File to, OutputStream out) throws IOException {
        HttpURLConnection c = connect(url);
        try {
            int code = c.getResponseCode();
            if (code == 404) return false;
            if (code != 200) throw new Trouble(Kata.f("ubuntu.com menjawab {0}. Coba lagi nanti.", code));
            long all = c.getContentLengthLong(), done = 0;
            MessageDigest d = MessageDigest.getInstance("SHA-256");
            int told = -1;
            try (InputStream in = c.getInputStream(); FileOutputStream f = new FileOutputStream(to)) {
                byte[] b = new byte[1 << 16];
                for (int n; (n = in.read(b)) > 0; ) {
                    f.write(b, 0, n);
                    d.update(b, 0, n);
                    done += n;
                    int percent = all > 0 ? (int) (done * 100 / all) : 0;
                    // This fails when whoever asked is gone, which ends the download.
                    if (percent != told) tell(out, "k Mengunduh Ubuntu 24.04: " + (told = percent) + "%");
                }
            }
            StringBuilder s = new StringBuilder();
            for (byte x : d.digest()) s.append(String.format("%02x", x));
            if (!s.toString().equals(sum)) throw new Trouble(Kata.t("Unduhan Ubuntu rusak atau berubah. Coba lagi."));
            return true;
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IOException(e);
        } finally {
            c.disconnect();
        }
    }

    // ---- Running ----

    private void start() throws IOException {
        stop();
        File libs = new File(ctx.getApplicationInfo().nativeLibraryDir), state = new File(dir, "state"), bundle = new File(dir, "bundle"),
                side = new File(dir, "bin"), sock = new File(dir, "jaring.sock");
        for (File f : new File[] {state, side, bundle}) {
            Ruang.deleteTree(f);
            if (!f.mkdirs()) throw new IOException("mkdir " + f);
        }
        sock.delete();
        // Android lets the app run programs from its library directory alone; gVisor looks for its parts by these names.
        for (String name : new String[] {"gvisor_sentry", "gvisor-sentry-prewarmer", "runsc-fd-parking", "gvisor-proc-umounter"})
            Files.createSymbolicLink(new File(side, name).toPath(), new File(libs, "libgv_" + name + ".so").toPath());
        File init = new File(root, "init"), part = new File(root, "init.new");
        Files.copy(new File(libs, "liblinuxagen.so").toPath(), part.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        if (!part.setExecutable(true, false) || !part.renameTo(init)) throw new IOException("init");
        if (LinuxRun.lost(root)) {
            File names = new File(root, "etc/resolv.conf");
            Files.deleteIfExists(names.toPath());
            write(names, LinuxRun.NAMES);
        }

        try (ServerSocket free = new ServerSocket(0, 1, InetAddress.getByAddress(new byte[] {127, 0, 0, 1}))) {
            port = free.getLocalPort();
        }
        token = secret();
        String config;
        try (InputStream in = ctx.getAssets().open("linux.json")) {
            java.io.ByteArrayOutputStream all = new java.io.ByteArrayOutputStream();
            byte[] b = new byte[8192];
            for (int n; (n = in.read(b)) > 0; ) all.write(b, 0, n);
            config = all.toString("UTF-8");
        }
        write(new File(bundle, "config.json"), config.replace("@PORT@", "" + port).replace("@TOKEN@", token).replace("@ROOT@", root.getPath()).replace("@ZONE@", zone()).replace("@MOUNTS@", mounts()));

        try {
            net = process(new File(libs, "libjaring.so").getPath(), sock.getPath()).redirectOutput(log).start();
            net.getOutputStream().close();
            until(() -> sock.exists(), net, 5000);
            sandbox = process(new File(libs, "librunsc.so").getPath(), "--root=" + state, "--TESTONLY-unsafe-nonroot", "--ignore-cgroups",
                    "--platform=systrap", "--network=sandbox", "--network-proxy-path=" + sock, "--net-raw", "--allow-packet-socket-write",
                    "--overlay2=none", "--directfs=false", "run", "--bundle", bundle.getPath(), "ubuntu")
                    .redirectOutput(ProcessBuilder.Redirect.appendTo(log)).start();
            sandbox.getOutputStream().close();
            until(this::answers, sandbox, 30000);
            Process here = sandbox;
            new Thread(() -> figures.keep(here), "ruang-angka").start();
        } catch (IOException e) {
            String why = tail();
            stop();
            throw e instanceof Trouble ? new Trouble(e.getMessage() + (why.isEmpty() ? "" : " (" + why + ")")) : e;
        }
        Log.i(TAG, "linux: up, " + dir.getName());
    }

    private final Figures figures = new Figures();

    /** The figures of the phone. A mount needs something in its place to be on. */
    private String mounts() throws IOException {
        StringBuilder s = new StringBuilder();
        figures.begin(new File(dir, "figures"));
        new File(root, "proc").mkdirs();
        for (String name : Figures.NAMES) {
            File at = new File(root, "proc/" + name);
            if (!at.exists()) write(at, "");
            s.append(mount("/proc/" + name, new File(dir, "figures/" + name).getPath()));
        }
        return s.toString();
    }

    private static String mount(String to, String from) {
        return ",{\"destination\":\"" + to + "\",\"type\":\"bind\",\"source\":" + org.json.JSONObject.quote(from) + ",\"options\":[\"rbind\",\"rw\"]}";
    }

    /**
     * What the phone's memory and processors do, in files that stand where Linux has its own in /proc: gVisor's tell of itself alone.
     * Android shows an app the memory and how long each processor was idle, but neither /proc/stat nor /proc/loadavg. So the first is
     * made of the idle times, all of the rest as "user", from when it started; and the load is the average of how many
     * processors were busy.
     */
    private final class Figures {
        static final String[] NAMES = {"meminfo", "stat", "loadavg"};
        private final int cpus = Runtime.getRuntime().availableProcessors();
        private final long[] idle = new long[cpus], busySum = new long[cpus], idleSum = new long[cpus];  // microseconds
        private final double[] load = new double[3];
        private File dir;
        private long at, started;

        void begin(File dir) throws IOException {
            this.dir = dir;
            dir.mkdirs();
            started = System.currentTimeMillis() / 1000;
            java.util.Arrays.fill(busySum, 0);
            java.util.Arrays.fill(idleSum, 0);
            java.util.Arrays.fill(load, 0);
            at = SystemClock.elapsedRealtimeNanos() / 1000;
            for (int i = 0; i < cpus; i++) idle[i] = idleTime(i);
            for (String name : NAMES) write(new File(dir, name), "");
            update();
        }

        void keep(Process sandbox) {
            PowerManager power = ctx.getSystemService(PowerManager.class);
            while (sandbox.isAlive() && sandbox == Ruang.this.sandbox) {
                SystemClock.sleep(power.isInteractive() ? 250 : 10000);  // alat yang mengukur sebentar, seperti docker stats, butuh angka yang baru
                try {
                    update();
                } catch (IOException e) {
                    Log.i(TAG, "linux: figures: " + e);
                    return;
                }
            }
        }

        private long idleTime(int cpu) {
            long all = 0;
            for (int k = 0; k < 16; k++) {
                byte[] b = new byte[24];
                try (FileInputStream in = new FileInputStream("/sys/devices/system/cpu/cpu" + cpu + "/cpuidle/state" + k + "/time")) {
                    int n = in.read(b);
                    all += Long.parseLong(new String(b, 0, Math.max(0, n), StandardCharsets.US_ASCII).trim());
                } catch (IOException | NumberFormatException e) {
                    break;
                }
            }
            return all;
        }

        private void update() throws IOException {
            long now = SystemClock.elapsedRealtimeNanos() / 1000, passed = Math.max(1, now - at), allBusy = 0, allIdle = 0;
            double running = 0;
            at = now;
            StringBuilder each = new StringBuilder();
            for (int i = 0; i < cpus; i++) {
                long t = idleTime(i), rest = Math.max(0, Math.min(passed, t - idle[i]));
                if (t == 0) rest = passed;  // it does not tell: not busy, for all that is known
                idle[i] = t;
                idleSum[i] += rest;
                busySum[i] += passed - rest;
                allIdle += idleSum[i];
                allBusy += busySum[i];
                running += (passed - rest) / (double) passed;
                each.append("cpu").append(i).append(' ').append(line(busySum[i], idleSum[i]));
            }
            put("stat", "cpu  " + line(allBusy, allIdle) + each + "intr 0\nctxt 0\nbtime " + started + "\nprocesses 1\nprocs_running "
                    + Math.max(1, Math.round(running)) + "\nprocs_blocked 0\nsoftirq 0 0 0 0 0 0 0 0 0 0 0\n");
            int[] minutes = {1, 5, 15};
            for (int i = 0; i < 3; i++) {
                double keep = Math.exp(-passed / 60e6 / minutes[i]);
                load[i] = load[i] * keep + running * (1 - keep);
            }
            put("loadavg", String.format(java.util.Locale.ROOT, "%.2f %.2f %.2f %d/%d 1\n", load[0], load[1], load[2], Math.max(1, Math.round(running)), cpus));
            put("meminfo", new String(Files.readAllBytes(new File("/proc/meminfo").toPath()), StandardCharsets.US_ASCII));
        }

        private String line(long busy, long idle) {
            return busy / 10000 + " 0 0 " + idle / 10000 + " 0 0 0 0 0 0\n";
        }

        /** In place: the sandbox has the file open. */
        private void put(String name, String what) throws IOException {
            byte[] b = what.getBytes(StandardCharsets.US_ASCII);
            try (RandomAccessFile f = new RandomAccessFile(new File(dir, name), "rw")) {
                f.write(b);
                if (f.length() > b.length) f.setLength(b.length);
            }
        }
    }

    /** The phone's time zone in a form that needs no zone files, which this Ubuntu comes without: WIB is &lt;+0700&gt;-7:00. */
    private static String zone() {
        int min = java.util.TimeZone.getDefault().getOffset(System.currentTimeMillis()) / 60000, abs = Math.abs(min);
        return String.format(java.util.Locale.ROOT, "<%s%02d%02d>%s%d:%02d", min < 0 ? "-" : "+", abs / 60, abs % 60, min < 0 ? "" : "-", abs / 60, abs % 60);
    }

    private ProcessBuilder process(String... cmd) {
        ProcessBuilder p = new ProcessBuilder(cmd).directory(dir).redirectErrorStream(true);
        p.environment().put("HOME", dir.getPath());
        p.environment().put("TMPDIR", dir.getPath());
        p.environment().put("GVISOR_SIDECAR_BINARIES_DIR", new File(dir, "bin").getPath());
        p.environment().put("GOMAXPROCS", "4");
        p.environment().put("JARING_IZIN", internet ? "umum" : "tertutup");
        p.environment().put("JARING_PORT", "" + port);
        p.environment().put("JARING_BOLEH", ports().getPath());
        return p;
    }

    private interface Check {
        boolean ok();
    }

    private static void until(Check c, Process p, long ms) throws IOException {
        for (long end = System.nanoTime() + ms * 1_000_000; !c.ok(); ) {
            if (!p.isAlive()) throw new Trouble(Kata.t("Ubuntu tidak bisa dinyalakan."));
            if (System.nanoTime() > end) throw new Trouble(Kata.t("Ubuntu terlalu lama menyala."));
            try {
                Thread.sleep(50);
            } catch (InterruptedException e) {
                throw new IOException(e);
            }
        }
    }

    /** The port opens on the phone only once the agent has asked for it. */
    private boolean answers() {
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress(InetAddress.getByAddress(new byte[] {127, 0, 0, 1}), port), 500);
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    private String tail() {
        try (FileInputStream in = new FileInputStream(log)) {
            long skip = Math.max(0, log.length() - 300);
            if (in.skip(skip) != skip) return "";
            byte[] b = new byte[300];
            int n = in.read(b);
            return n <= 0 ? "" : new String(b, 0, n, StandardCharsets.UTF_8).trim().replace('\n', ' ');
        } catch (IOException e) {
            return "";
        }
    }

    private void stop() {
        if (running()) {
            try (Socket s = new Socket(InetAddress.getByAddress(new byte[] {127, 0, 0, 1}), port)) {
                s.setSoTimeout(13000);  // containers get some seconds to end
                byte[] who = token.getBytes(StandardCharsets.UTF_8), what = "mati".getBytes(StandardCharsets.UTF_8);
                int n = who.length + 1 + what.length;
                s.getOutputStream().write(ByteBuffer.allocate(4 + n).order(ByteOrder.LITTLE_ENDIAN).putInt(n).put(who).put((byte) 0).put(what).array());
                while (s.getInputStream().read() >= 0) { }
                sandbox.waitFor(3, TimeUnit.SECONDS);
            } catch (IOException | InterruptedException e) {
                Log.i(TAG, "linux: stop: " + e);
            }
        }
        for (Process p : new Process[] {sandbox, net}) if (p != null) p.destroyForcibly();
        sandbox = net = null;
        // The sandbox is a process of its own, which outlives a runsc that was killed; so do those of an app process that died.
        String libs = ctx.getApplicationInfo().nativeLibraryDir + "/";
        File[] all = new File("/proc").listFiles();
        if (all != null) for (File p : all) {
            if (!p.getName().matches("[0-9]+")) continue;
            try {
                String exe = Files.readSymbolicLink(new File(p, "exe").toPath()).toString();
                if (exe.startsWith(libs) && exe.substring(libs.length()).matches("(librunsc|libjaring|libgv_.*)\\.so"))
                    android.os.Process.killProcess(Integer.parseInt(p.getName()));
            } catch (IOException | SecurityException ignored) {
            }
        }
    }

    /** Beserta isinya; tautannya sendiri yang dihapus, bukan tujuannya. Yang tidak bisa dihapus dilewati. */
    static void deleteTree(File top) {
        java.util.ArrayDeque<File> left = new java.util.ArrayDeque<>(), folders = new java.util.ArrayDeque<>();
        left.push(top);
        while (!left.isEmpty()) {
            File at = left.pop();
            String[] in = Files.isSymbolicLink(at.toPath()) ? null : at.list();
            if (in == null) at.delete();
            else {
                folders.push(at);
                for (String n : in) left.push(new File(at, n));
            }
        }
        for (File d : folders) d.delete();  // yang terdalam dulu
    }
}
