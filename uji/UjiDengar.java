package id.voriella.voriella;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.*;
import java.util.*;

/** Kapan orang selesai bicara. Argumen: folder rekaman f32 16 kHz, boleh kosong. */
public final class UjiDengar {
    static int failed;

    static void ok(String what, boolean good) {
        System.out.println((good ? "ok    " : "GAGAL ") + what);
        if (!good) failed++;
    }

    static short[] noise(double s, double rms, Random r) {
        short[] a = new short[(int) (s * 16000)];
        for (int i = 0; i < a.length; i++) a[i] = (short) (r.nextGaussian() * rms);
        return a;
    }

    /** Detik ketika dianggap selesai, atau -1. */
    static double end(AsistenDengar d, short[]... all) {
        int at = 0;
        for (short[] a : all) for (int i = 0; i < a.length; i += 1600) {
            short[] b = Arrays.copyOfRange(a, i, Math.min(a.length, i + 1600));
            at += b.length;
            if (d.done(b, b.length)) return at / 16000.0;
        }
        return -1;
    }

    public static void main(String[] x) throws Exception {
        Random r = new Random(1);
        for (double bg : new double[] {5, 60, 250}) {
            AsistenDengar d = new AsistenDengar();
            double t = end(d, noise(1, bg, r), noise(2, 3000, r), noise(1, bg, r), noise(2, 3000, r), noise(5, bg, r));
            ok("latar " + bg + ": jeda 1 detik tidak memotong, selesai di " + t, d.heard() && t > 7.5 && t < 8.3);
        }
        AsistenDengar d = new AsistenDengar();
        ok("hening: berhenti sesudah 8 detik", Math.abs(end(d, noise(20, 30, r)) - 8) < .2 && !d.heard());
        d = new AsistenDengar();
        ok("ketukan bukan ucapan", end(d, noise(2, 30, r), noise(.06, 8000, r), noise(20, 30, r)) > 7 && !d.heard());
        short[][] talk = new short[360][];  // 90 detik bicara tanpa berhenti: suku kata dan sela pendek
        for (int i = 0; i < talk.length; i++) talk[i] = i % 2 == 0 ? noise(.4, 3000, r) : noise(.1, 60, r);
        double most = end(new AsistenDengar(), talk);
        ok("bicara terus: tidak dipotong sampai 60 detik, berhenti di " + most, Math.abs(most - 60) < .3);
        ok("teks dan nama", AsistenDengar.text("[{\"text\":\"Vorila,\",\"start\":0},{\"text\":\"buka\"}]\n\n[{\"text\":\"Notepad.\"}]\n").equals("Voriella, buka Notepad.")
                && AsistenDengar.text("[]\n").isEmpty() && AsistenDengar.text("[{\"text\":\"memori lama\"}]").equals("memori lama"));
        if (x.length > 0) {
            int cut = 0, never = 0, n = 0, deaf = 0;
            try (DirectoryStream<Path> s = Files.newDirectoryStream(Paths.get(x[0]), "*.f32")) {
                for (Path p : s) {
                    ByteBuffer b = ByteBuffer.wrap(Files.readAllBytes(p)).order(ByteOrder.LITTLE_ENDIAN);
                    short[] a = new short[b.remaining() / 4];
                    double e = 0;
                    for (int i = 0; i < a.length; i++) { a[i] = (short) (Math.max(-1, Math.min(1, b.getFloat())) * 32767); }
                    d = new AsistenDengar();
                    double t = end(d, noise(.5, 20, r), a, noise(4, 20, r));
                    n++;
                    if (!d.heard()) deaf++;
                    else if (t < 0) never++;
                    else if (t < .5 + a.length / 16000.0 - 1.5) cut++;
                }
            }
            System.out.println("rekaman " + n + ": terpotong sebelum habis " + cut + ", tidak pernah selesai " + never + ", tidak terdengar " + deaf);
        }
        System.exit(failed);
    }
}
