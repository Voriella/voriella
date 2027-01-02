package id.voriella.voriella;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.BooleanSupplier;

/** One line of bash, run by the agent in Linux (linux/agen/main.go). Without Android, so that uji can run it. */
final class LinuxRun {
    /**
     * Di depan tiap perintah Voriella. Batas memori per program: yang kebablasan mati sendiri, bukan membuat Android menutup aplikasi.
     * Perintah docker memesan alamat jauh lebih banyak dari yang dipakainya dan mati di bawah batas itu, jadi ia dibebaskan.
     */
    static final String LIMIT = "[ -e /usr/local/bin/docker ] || [ ! -x /usr/bin/docker ] || { printf '#!/bin/sh\\nulimit -v unlimited\\nexec /usr/bin/docker \"$@\"\\n' > /usr/local/bin/docker"
            + " && chmod 755 /usr/local/bin/docker; }; ulimit -S -v 1500000";
    /** Alamat pencari nama di internet. Paket seperti systemd-resolved menggantinya dengan tautan ke layanan yang tidak ada di ruangnya. */
    static final String NAMES = "nameserver 1.1.1.1\nnameserver 8.8.8.8\n";
    private static final int KEPT = 200000;

    int code;
    String out;

    /** root: folder ruangnya. Tautan tidak diikuti: tujuannya dibaca dari HP, bukan dari ruangnya. */
    static boolean lost(java.io.File root) {
        java.nio.file.Path p = new java.io.File(root, "etc/resolv.conf").toPath();
        if (!java.nio.file.Files.isRegularFile(p, java.nio.file.LinkOption.NOFOLLOW_LINKS)) return true;
        try {
            for (String l : java.nio.file.Files.readAllLines(p, StandardCharsets.ISO_8859_1)) if (l.matches("\\s*nameserver\\s+(?!127\\.|::1\\b)\\S.*")) return false;
            return true;
        } catch (IOException e) {
            return false;
        }
    }

    /** As root, for so many seconds at most. `given`: a variable, NAME=value, or null. Only the beginning of a long output is kept. */
    static LinuxRun run(int port, String token, String line, String folder, int seconds, String given, BooleanSupplier alive) throws IOException, InterruptedException {
        return run(port, token, line, folder, seconds, given, null, alive);
    }

    /** feed: masukan programnya, atau null. Programnya harus membacanya sampai habis tanpa banyak keluaran. */
    static LinuxRun run(int port, String token, String line, String folder, int seconds, String given, java.io.InputStream feed, BooleanSupplier alive) throws IOException, InterruptedException {
        List<String> what = new ArrayList<>(Arrays.asList(token, "jalan", "0", "80", "24", "root", folder, given == null ? "langsung" : "langsung+1"));
        if (given != null) what.add(given.replace("\0", ""));
        what.addAll(Arrays.asList("/usr/bin/timeout", "-k", "3", "" + seconds, "/bin/bash", "-c", line.replace("\0", "")));
        byte[] all = String.join("\0", what).getBytes(StandardCharsets.UTF_8);
        if (all.length > 100000) throw new IOException("Perintahnya terlalu panjang.");
        long end = System.nanoTime() + (seconds + 10) * 1_000_000_000L;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        boolean more = false;
        try (Socket s = new Socket()) {
            s.connect(new InetSocketAddress(InetAddress.getByAddress(new byte[] {127, 0, 0, 1}), port), 2000);
            s.setSoTimeout(20000);
            s.getOutputStream().write(ByteBuffer.allocate(4 + all.length).order(ByteOrder.LITTLE_ENDIAN).putInt(all.length).put(all).array());
            byte[] part = new byte[32768];
            for (int n; feed != null && (n = feed.read(part)) > 0; ) {
                if (Thread.interrupted()) throw new InterruptedException();
                if (System.nanoTime() > end) throw new IOException("Linux tidak menjawab.");
                s.getOutputStream().write(ByteBuffer.allocate(5 + n).order(ByteOrder.LITTLE_ENDIAN).put((byte) 0).putInt(n).put(part, 0, n).array());
            }
            // 1 is the end of its input.
            s.getOutputStream().write(ByteBuffer.allocate(5).order(ByteOrder.LITTLE_ENDIAN).put((byte) 1).putInt(0).array());
            DataInputStream in = new DataInputStream(new BufferedInputStream(s.getInputStream(), 1 << 16));
            while (true) {
                while (in.available() < 5) {  // closing the socket, on the way out, ends the program
                    Thread.sleep(20);
                    if (!alive.getAsBoolean()) throw new IOException("Linux mati sebelum perintahnya selesai.");
                    if (System.nanoTime() > end) throw new IOException("Linux tidak menjawab.");
                }
                int kind = in.readByte(), n = Integer.reverseBytes(in.readInt());
                if (n < 0 || n > 1 << 20) throw new IOException("frame");
                byte[] b = new byte[n];
                in.readFully(b);
                if (kind == 3) {
                    LinuxRun d = new LinuxRun();
                    d.code = n < 1 ? -1 : b[0] & 255;
                    d.out = out.toString("UTF-8") + (more ? "\n[keluaran selanjutnya dibuang]" : "");
                    return d;
                }
                int keep = Math.min(n, KEPT - out.size());
                more |= keep < n;
                out.write(b, 0, keep);
            }
        }
    }

    String told() {
        return (code == 124 || code == 137 ? "Dihentikan karena melewati batas waktu" : "Kode keluar " + code) + (out.trim().isEmpty() ? ", tanpa keluaran." : ". Keluaran:\n" + out);
    }
}
