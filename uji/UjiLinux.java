package id.voriella.voriella;

/** LinuxRun dengan agen yang sebenarnya. Dijalankan uji/linux.sh. */
public final class UjiLinux {
    static int failed;

    static void ok(String what, boolean good) {
        System.out.println((good ? "ok    " : "GAGAL ") + what);
        if (!good) failed++;
    }

    static LinuxRun run(String line, int s, String given) throws Exception {
        return LinuxRun.run(Integer.parseInt(System.getenv("LINUX_PORT")), "uji", line, "/tmp", s, given, () -> true);
    }

    public static void main(String[] a) throws Exception {
        LinuxRun r = run("echo halo é; echo salah >&2; pwd; exit 7", 10, null);
        ok("keluaran, galat, folder, kode", r.code == 7 && r.out.contains("halo é") && r.out.contains("salah") && r.out.contains("/tmp"));
        String odd = "kutip ' \" $HOME `id` \\ \n baris é";
        r = run("printf %s \"$ISI\"", 10, "ISI=" + odd);
        ok("isi catatan utuh, tidak dijalankan", r.code == 0 && r.out.equals(odd));
        ok("tanpa masukan: tidak menunggu", run("cat; echo x", 10, null).out.equals("x\n"));
        byte[] big = new byte[3_000_001];
        new java.util.Random(7).nextBytes(big);
        StringBuilder hex = new StringBuilder();
        for (byte x : java.security.MessageDigest.getInstance("SHA-256").digest(big)) hex.append(String.format("%02x", x));
        String sum = hex.toString();
        for (String want : new String[] {"foto é (1).tar.gz", "foto é (1).tar 2.gz"}) {
            r = LinuxRun.run(Integer.parseInt(System.getenv("LINUX_PORT")), "uji", Lampiran.COPY, "/", 20, "KE=/tmp/kiriman/a/foto é (1).tar.gz", new java.io.ByteArrayInputStream(big), () -> true);
            ok("lampiran disalin: " + r.out, r.code == 0 && r.out.equals(want) && run("sha256sum < \"$F\"", 10, "F=/tmp/kiriman/a/" + want).out.startsWith(sum));
        }
        r = LinuxRun.run(Integer.parseInt(System.getenv("LINUX_PORT")), "uji", Lampiran.COPY, "/", 20, "KE=/dev/null/a/x", new java.io.ByteArrayInputStream(big), () -> true);
        ok("tidak bisa ditulis: ketahuan, tidak macet", r.code != 0);
        long t = System.nanoTime();
        r = run("sleep 30", 1, null);
        ok("batas waktu", r.code == 124 && System.nanoTime() - t < 6e9 && r.told().contains("batas waktu"));
        r = run("head -c 5000000 /dev/zero | tr '\\0' a", 20, null);
        ok("keluaran besar dipotong", r.code == 0 && r.out.length() < 201000 && r.out.contains("dibuang"));
        ok("program latar tidak menahan", run("sleep 20 & echo y", 10, null).out.equals("y\n"));
        ok("batas memori", run("ulimit -v 1500000; perl -e '$x = \"a\" x 2000000000; print 1'", 20, null).code != 0);
        Thread me = Thread.currentThread();
        new Thread(() -> {
            try {
                Thread.sleep(500);
            } catch (InterruptedException ignored) {
            }
            me.interrupt();
        }).start();
        try {
            run("sleep 27", 60, null);
            ok("dihentikan pengguna", false);
        } catch (InterruptedException e) {
            Thread.sleep(500);
            ok("dihentikan pengguna: programnya ikut mati", run("for p in /proc/[0-9]*; do tr '\\0' ' ' < $p/cmdline 2>/dev/null; echo; done | grep -c '^sleep 27'", 10, null).out.trim().equals("0"));
        }
        System.out.println(failed == 0 ? "SEMUA LULUS" : failed + " GAGAL");
        System.exit(failed);
    }
}
