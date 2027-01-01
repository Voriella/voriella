package id.voriella.voriella;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.util.Log;

import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Queue;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Port di ruang Voriella yang boleh dibuka di 127.0.0.1 HP, masing-masing atas izin pengguna. Daftarnya dibaca jaring (JARING_BOLEH) dan
 * berada di luar jangkauan ruang itu. Selama ada yang boleh dan ruangnya menyala, bunyi kosong diputar: beberapa HP (Infinix) membekukan
 * aplikasi beberapa detik sesudah ditinggal, kecuali yang bersuara, sehingga peramban tidak akan mendapat jawaban.
 */
final class AsistenPort {
    /** Yang baru dibuka: percakapan menawarkan membukanya di peramban. */
    static final Queue<Integer> opened = new ConcurrentLinkedQueue<>();
    private static final int RATE = 48000;

    private final File file;
    private final AsistenDiri self;
    private AudioTrack track;

    AsistenPort(File file, AsistenDiri self) {
        this.file = file;
        this.self = self;
    }

    synchronized TreeSet<Integer> all() {
        TreeSet<Integer> l = new TreeSet<>();
        try {
            if (file.isFile()) for (String s : new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8).trim().split("\\s+")) if (!s.isEmpty()) l.add(Integer.parseInt(s));
        } catch (IOException | NumberFormatException e) {
            Log.w("Voriella", "voriella: port", e);
        }
        return l;
    }

    private void keep(TreeSet<Integer> l) throws IOException {
        StringBuilder b = new StringBuilder();
        for (int p : l) b.append(p).append('\n');
        File part = new File(file.getPath() + ".baru");
        Files.write(part.toPath(), b.toString().getBytes(StandardCharsets.UTF_8));
        Files.move(part.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        hold(self.on());
    }

    synchronized void close(Integer port) throws IOException {
        TreeSet<Integer> l = all();
        if (port == null) l.clear();
        else l.remove(port);
        keep(l);
    }

    private synchronized void allow(int port) throws IOException {
        TreeSet<Integer> l = all();
        if (l.contains(port)) return;
        try (ServerSocket s = new ServerSocket(port, 1, InetAddress.getByAddress(new byte[] {127, 0, 0, 1}))) {
            l.add(port);
        } catch (IOException e) {
            throw new IOException(Kata.f("Port {0} sudah dipakai aplikasi lain di HP ini. Pakai port lain.", port));
        }
        keep(l);
    }

    private static boolean answers(int port) {
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress(InetAddress.getByAddress(new byte[] {127, 0, 0, 1}), port), 500);
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    /** on: ruangnya menyala. */
    synchronized void hold(boolean on) {
        boolean want = on && !all().isEmpty();
        if (want == (track != null)) return;
        if (!want) {
            track.release();
            track = null;
            return;
        }
        track = silence();
    }

    /** Bunyi kosong: tanpa itu HP membekukan aplikasi beberapa detik sesudah pindah ke belakang. Null bila tidak bisa. */
    static AudioTrack silence() {
        try {
            AudioTrack t = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                    .setAudioFormat(new AudioFormat.Builder().setSampleRate(RATE).setEncoding(AudioFormat.ENCODING_PCM_16BIT).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setTransferMode(AudioTrack.MODE_STATIC).setBufferSizeInBytes(RATE * 2).build();
            t.write(new short[RATE], 0, RATE);
            t.setLoopPoints(0, RATE, -1);
            t.play();
            return t;
        } catch (RuntimeException e) {
            Log.i("Voriella", "voriella: bunyi kosong: " + e);
            return null;
        }
    }

    private static int port(JSONObject in) {
        int p = in.optInt("port");
        if (p < 1024 || p > 65535) throw new IllegalArgumentException("Port harus 1024 sampai 65535. Port di bawah itu tidak bisa dibuka di HP: petakan ke yang lebih tinggi, misalnya -p 8080:80.");
        return p;
    }

    /** Penjelasan sebelum sebuah port dibuka. */
    String asks() {
        return Kata.f("Peramban dan aplikasi lain di HP ini bisa membukanya; komputer lain tidak. Selama terbuka dan ruangnya menyala, {0} tetap berjalan di belakang dan memakai baterai. Bisa ditutup kapan saja.", AsistenAgen.NAME);
    }

    /** Dibuka, lalu ditunggu sampai ada yang menjawab. Agen di ruangnya melaporkan port tiap 2 detik, dan jaring membaca izinnya tiap detik. */
    boolean open(int port) throws IOException, InterruptedException {
        allow(port);
        for (int i = 0; i < 20; i++) {
            if (answers(port)) return true;
            Thread.sleep(500);
        }
        return false;
    }

    void tools(List<AsistenAgen.Alat> l) {
        l.add(new AsistenAgen.Alat("buka_port", "Buka satu port dari ruangmu di HP ini, supaya pengguna bisa membuka halaman web atau layanan yang kamu jalankan di peramban HP: http://localhost:<port>. "
                + "Jalankan dulu layanannya. Jaringan rumah dan internet tetap tidak bisa menjangkaunya.",
                "port", "integer", "1024 sampai 65535", "untuk", "string", "Apa yang ada di port itu, beberapa kata") {
            @Override
            String asks(JSONObject in) {
                int p = port(in);
                return all().contains(p) ? null : Kata.f("Buka port {0} di HP ini?", p) + "\n\n" + Kata.f("Untuk: {0}", in.optString("untuk")) + "\n\n" + AsistenPort.this.asks();
            }

            @Override
            String verb(JSONObject in) {
                return "Buka";
            }

            @Override
            String doing(JSONObject in) {
                return Kata.f("Membuka port {0}", in.optInt("port"));
            }

            @Override
            String run(JSONObject in) throws Exception {
                int p = port(in);
                if (open(p)) {
                    opened.remove(p);
                    opened.add(p);
                    return "Terbuka: http://localhost:" + p + " di peramban HP. Tombol untuk membukanya ditampilkan di percakapan.";
                }
                return "Diizinkan, tetapi belum ada yang mendengarkan di port " + p + " di ruangmu. Port itu terbuka sendiri begitu layanannya jalan; periksa dulu layanannya, lalu panggil alat ini lagi.";
            }
        });
        l.add(new AsistenAgen.Alat("tutup_port", "Tutup lagi port yang dibuka dengan buka_port.", "port", "integer", "Portnya") {
            @Override
            String doing(JSONObject in) {
                return Kata.f("Menutup port {0}", in.optInt("port"));
            }

            @Override
            String run(JSONObject in) throws Exception {
                close(port(in));
                return "Ditutup. Yang masih dibuka: " + all();
            }
        });
    }
}
