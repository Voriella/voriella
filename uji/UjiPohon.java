package id.voriella.voriella;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

/** Aturan pohon evolusi: siapa yang boleh diubah, dihapus, dan dipakai. */
final class UjiPohon {
    private static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
        System.out.println("lulus: " + what);
    }

    interface Job {
        void run() throws Exception;
    }

    private static boolean refused(Job j) throws Exception {
        try {
            j.run();
            return false;
        } catch (IOException e) {
            return true;
        }
    }

    private static File made(File dir) throws IOException {
        File f = new File(dir, "hasil");
        Files.write(f.toPath(), new byte[] {1});
        return f;
    }

    public static void main(String[] a) throws Exception {
        File dir = Files.createTempDirectory("pohon").toFile();
        Pohon p = new Pohon(dir);
        check(p.active() == 0 && p.all().isEmpty() && p.leaf(0), "pohon kosong memakai yang asli");
        check(refused(() -> p.plant(5, 0, "x", "x", "0.9.0", made(dir))), "nomor yang tidak diberikan ditolak");
        int one = p.next(), two = p.next(), three = p.next();
        p.plant(one, 0, "Satu", "m", "0.9.0", made(dir));
        p.plant(two, one, "Dua", "m", "0.9.0", made(dir));
        check(!p.code(p.get(one)).canWrite() || System.getProperty("user.name").equals("root"), "kodenya tidak bisa ditulis");
        check(refused(() -> p.plant(three, 9, "x", "x", "0.9.0", made(dir))), "induk yang tidak ada ditolak");
        check(refused(() -> p.plant(one, 0, "x", "x", "0.9.0", made(dir))), "yang punya anak tidak bisa diubah");
        check(refused(() -> p.remove(one)), "yang punya anak tidak bisa dihapus");
        p.use(two);
        check(p.active() == two && !p.stale(), "titik dipakai");
        check(refused(() -> p.remove(two)), "yang dipakai tidak bisa dihapus");
        File old = p.code(p.get(two));
        p.plant(two, one, "Dua lagi", "m", "0.9.1", made(dir));
        check(p.stale() && old.isFile() && p.get(two).revision == 2 && p.get(two).base.equals("0.9.1"), "yang sedang dipakai diubah tanpa membuang kodenya");
        p.use(two);
        check(!p.stale() && !old.isFile(), "revisi lama dibuang sesudah berganti");
        p.use(0);
        p.remove(two);
        p.remove(one);
        check(p.all().isEmpty() && p.next() == 4, "nomor tidak dipakai ulang");
        check(refused(() -> p.use(one)), "yang sudah dihapus tidak bisa dipakai");
    }
}
