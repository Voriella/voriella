package id.voriella.voriella;

import android.annotation.SuppressLint;
import android.content.Context;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.concurrent.TimeUnit;
import java.util.zip.GZIPInputStream;

/**
 * Mendengar satu ucapan dan menuliskannya, seluruhnya di HP: TinyASR, di proses libtelinga.so yang hanya hidup selama itu
 * (suara/telinga.c). Suaranya tidak disimpan.
 */
final class AsistenTelinga {
    interface Listener {
        /** Selagi merekam: 0 sampai 1. */
        void loud(float level);

        /** Selesai merekam, sekarang menulis. */
        void writing();

        /** Teksnya; atau null dan apa yang salah, yang juga null bila dibatalkan. */
        void done(String text, String wrong);
    }

    private static final String[] PARTS = {"id-ms.tzf", "silero_vad.onnx"};
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    private final Context ctx;
    private final Listener l;
    private volatile boolean enough, dropped;
    private volatile Process ear;

    /** Izin mikrofon harus sudah ada. */
    AsistenTelinga(Context c, Listener l) {
        ctx = c.getApplicationContext();
        this.l = l;
        new Thread(this::work, "voriella-telinga").start();
    }

    /** Cukup: tuliskan yang sudah terdengar. */
    void finish() {
        enough = true;
    }

    void cancel() {
        dropped = enough = true;
        Process p = ear;
        if (p != null) p.destroyForcibly();
    }

    private void tell(Runnable r) {
        MAIN.post(() -> {
            if (!dropped) r.run();
        });
    }

    private void work() {
        try {
            byte[] sound = record();
            if (dropped) return;
            if (sound == null) {
                tell(() -> l.done(null, Kata.t("Tidak ada suara yang terdengar.")));
                return;
            }
            tell(l::writing);
            String text = write(sound);
            tell(() -> l.done(text.isEmpty() ? null : text, text.isEmpty() ? Kata.t("Ucapannya tidak tertangkap. Coba lagi lebih dekat ke HP.") : null));
        } catch (Exception e) {
            // Ditutup selagi menulis: prosesnya memang dihentikan.
            if (dropped) return;
            Log.w("Voriella", "voriella: telinga", e);
            tell(() -> l.done(null, e instanceof IOException && e.getMessage() != null ? e.getMessage() : Kata.t("Pendengaran bermasalah.")));
        }
    }

    @SuppressLint("MissingPermission")
    private byte[] record() throws IOException {
        int least = AudioRecord.getMinBufferSize(AsistenDengar.RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        AudioRecord r = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, AsistenDengar.RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
                Math.max(least, AsistenDengar.RATE * 2));
        try {
            if (r.getState() != AudioRecord.STATE_INITIALIZED) throw new IOException(Kata.t("Mikrofon tidak bisa dibuka."));
            r.startRecording();
            if (r.getRecordingState() != AudioRecord.RECORDSTATE_RECORDING) throw new IOException(Kata.t("Mikrofon sedang dipakai aplikasi lain."));
            AsistenDengar until = new AsistenDengar();
            ByteArrayOutputStream all = new ByteArrayOutputStream();
            short[] b = new short[AsistenDengar.RATE / 10];
            boolean byHand = false;
            while (true) {
                int n = r.read(b, 0, b.length);
                if (n <= 0) throw new IOException(Kata.t("Mikrofon berhenti."));
                for (int i = 0; i < n; i++) {
                    all.write(b[i]);
                    all.write(b[i] >> 8);
                }
                float level = AsistenDengar.loud(b, n);
                tell(() -> l.loud(level));
                boolean done = until.done(b, n);
                if (enough) byHand = true;
                if (done || byHand) break;
            }
            // Yang dihentikan sendiri selalu dicoba, juga bila terlalu pelan menurut hitungan di atas.
            return until.heard() || byHand ? all.toByteArray() : null;
        } finally {
            r.release();
        }
    }

    /** Modelnya dibuka dari APK sekali, dan lagi sesudah APK baru. */
    private static synchronized File parts(Context c) throws IOException {
        File dir = new File(c.getFilesDir(), "telinga"), mark = new File(dir, "versi");
        String version;
        try {
            version = "" + c.getPackageManager().getPackageInfo(c.getPackageName(), 0).lastUpdateTime;
        } catch (android.content.pm.PackageManager.NameNotFoundException e) {
            throw new IOException(e);
        }
        if (mark.isFile() && new String(Files.readAllBytes(mark.toPath()), StandardCharsets.US_ASCII).equals(version)) return dir;
        mark.delete();
        dir.mkdirs();
        for (String name : PARTS) {
            try (InputStream in = new GZIPInputStream(c.getAssets().open("suara/" + name + ".gz"), 1 << 16); OutputStream out = new FileOutputStream(new File(dir, name))) {
                byte[] b = new byte[1 << 16];
                for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
            } catch (IOException e) {
                Log.w("Voriella", "voriella: model suara", e);
                throw new IOException(Kata.t("Model suara tidak bisa dibuka. Periksa sisa penyimpanan HP."));
            }
        }
        Files.write(mark.toPath(), version.getBytes(StandardCharsets.US_ASCII));
        return dir;
    }

    private static File model(Context c, String[] m) {
        return new File(c.getFilesDir(), "telinga-" + m[1].substring(0, 16) + ".tzf");
    }

    /** m dari Bahasa.ear. */
    static boolean have(Context c, String[] m) {
        return model(c, m).isFile();
    }

    /** Dari tempat pembuat TinyASR, satu versi yang dikunci, dan diperiksa sidiknya. Bukan dari thread layar. */
    static void fetch(Context c, String[] m) throws IOException {
        File to = model(c, m), part = new File(to.getPath() + ".baru"), pack = new File(to.getPath() + ".gz");
        long size = Long.parseLong(m[2]);
        if (c.getFilesDir().getUsableSpace() < 4 * size) throw new IOException(Kata.t("Penyimpanan HP hampir penuh."));
        java.net.HttpURLConnection h = null;
        try {
            String at = new org.json.JSONObject(Bahasa.asset(c, "dengar.json")).getString("revisi");
            h = (java.net.HttpURLConnection) new java.net.URL("https://huggingface.co/TelegramMessenger/TinyASR/resolve/" + at + "/models/" + m[0]).openConnection();
            h.setConnectTimeout(15000);
            h.setReadTimeout(30000);
            if (h.getResponseCode() != 200) throw new IOException(Kata.f("Unduhannya ditolak ({0}). Coba lagi nanti.", h.getResponseCode()));
            java.security.MessageDigest d = java.security.MessageDigest.getInstance("SHA-256");
            byte[] b = new byte[1 << 16];
            long got = 0;
            try (InputStream in = h.getInputStream(); OutputStream out = new FileOutputStream(pack)) {
                for (int n; (n = in.read(b)) > 0 && got <= size; got += n) {
                    d.update(b, 0, n);
                    out.write(b, 0, n);
                }
            }
            StringBuilder s = new StringBuilder();
            for (byte x : d.digest()) s.append(String.format("%02x", x));
            if (!s.toString().equals(m[1])) throw new IOException(Kata.t("Unduhannya terputus atau berubah. Coba lagi."));
            try (InputStream in = new GZIPInputStream(new java.io.FileInputStream(pack), 1 << 16); OutputStream out = new FileOutputStream(part)) {
                for (int n; (n = in.read(b)) > 0; ) out.write(b, 0, n);
            }
            if (!part.renameTo(to)) throw new IOException("rename " + to);
        } catch (java.net.UnknownHostException | java.net.SocketException | java.net.SocketTimeoutException | javax.net.ssl.SSLException e) {
            throw new IOException(Kata.t("Unduhannya terputus. Periksa internet HP, lalu coba lagi."));
        } catch (org.json.JSONException | java.security.NoSuchAlgorithmException e) {
            throw new IOException(e);
        } finally {
            if (h != null) h.disconnect();
            pack.delete();
            part.delete();
        }
    }

    /** Satu potongan pendek langsung menjadi teks; kosong bila tidak ada kata. Bukan di thread utama. */
    static String once(Context c, byte[] sound) throws Exception {
        File dir = parts(c);
        Process p = new ProcessBuilder(c.getApplicationInfo().nativeLibraryDir + "/libtelinga.so", new File(dir, PARTS[0]).getPath(), new File(dir, PARTS[1]).getPath(),
                "id", AsistenAgen.NAME).redirectError(new File("/dev/null")).start();
        Runnable late = p::destroyForcibly;
        MAIN.postDelayed(late, 15000);
        try {
            try (OutputStream out = p.getOutputStream()) {
                out.write(sound);
            }
            ByteArrayOutputStream all = new ByteArrayOutputStream();
            byte[] b = new byte[8192];
            for (int n; (n = p.getInputStream().read(b)) > 0; ) all.write(b, 0, n);
            return AsistenDengar.text(all.toString("UTF-8"));
        } finally {
            MAIN.removeCallbacks(late);
            p.destroyForcibly();
        }
    }

    private String write(byte[] sound) throws Exception {
        File dir = parts(ctx);
        String[] other = Bahasa.ear(ctx);
        File model = other == null ? new File(dir, PARTS[0]) : model(ctx, other);
        Process p = ear = new ProcessBuilder(ctx.getApplicationInfo().nativeLibraryDir + "/libtelinga.so", model.getPath(), new File(dir, PARTS[1]).getPath(),
                other == null ? "id" : other[3], AsistenDengar.WORDS).redirectError(new File("/dev/null")).start();
        try {
            if (dropped) return "";
            // Hasilnya baru keluar sesudah semua suara masuk, jadi tidak bisa saling menunggu.
            try (OutputStream out = p.getOutputStream()) {
                out.write(sound);
            }
            MAIN.postDelayed(p::destroyForcibly, 60000);
            ByteArrayOutputStream all = new ByteArrayOutputStream();
            byte[] b = new byte[8192];
            for (int n; (n = p.getInputStream().read(b)) > 0; ) all.write(b, 0, n);
            if (!p.waitFor(5, TimeUnit.SECONDS) || p.exitValue() != 0) throw new IOException(Kata.t("Ucapannya tidak bisa dituliskan. Coba lagi."));
            return AsistenDengar.text(all.toString("UTF-8"));
        } finally {
            p.destroyForcibly();
            ear = null;
        }
    }
}
