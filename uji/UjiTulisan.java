package id.voriella.voriella;

public final class UjiTulisan {
    static int failed;

    static void ok(String in, String want) {
        Tulisan t = new Tulisan(in);
        StringBuilder b = new StringBuilder(t.text);
        for (int[] p : t.parts) b.append("|").append("BIC".charAt(p[0])).append(':').append(t.text, p[1], p[2]);
        boolean good = b.toString().equals(want);
        System.out.println((good ? "ok    " : "GAGAL ") + b.toString().replace("\n", "/") + (good ? "" : "   seharusnya " + want.replace("\n", "/")));
        if (!good) failed++;
    }

    public static void main(String[] a) {
        ok("Layar **Docker** jadi.", "Layar Docker jadi.|B:Docker");
        ok("- **Tambah** — satu\n- `docker ps`", "• Tambah — satu\n• docker ps|B:Tambah|C:docker ps");
        ok("## Hasil\nBaik *sekali*", "Hasil\nBaik sekali|B:Hasil|I:sekali");
        ok("a\n```sh\nls **x**\n```\nb", "a\nls **x**\nb|C:ls **x**");
        ok("2 * 3 * 4, 2**3**4, nama_berkas_ini", "2 * 3 * 4, 2**3**4, nama_berkas_ini");
        ok("belum **selesai", "belum **selesai");
        ok("buka [situs](https://a.id/x) ya", "buka situs (https://a.id/x) ya");
        ok("**tebal `kode` *miring***", "tebal kode miring|C:kode|I:miring|B:tebal kode miring");
        ok("\\*bukan\\* `**juga bukan**`", "*bukan* **juga bukan**|C:**juga bukan**");
        ok("1. satu\n  - dua\n---\n", "1. satu\n  • dua\n———\n");
        ok("a\n\n| Komponen | Kondisi |\n|---|:--:|\n| Baterai | **34%** |\n| RAM | |\n\nb", "a\n\n• Baterai: 34%\n• RAM\n\nb|B:Baterai|B:34%|B:RAM");
        ok("Nama | Status | Port\n--- | --- | ---\nweb | jalan | 80\n| | mati | a\\|b |", "• web: Status jalan; Port 80\n• Status mati; Port a|b|B:web");
        ok("| A | B |\n|---|---|", "A, B");
        ok("ls | grep x\n--- lalu", "ls | grep x\n--- lalu");
        ok("```\n| a | b |\n|---|---|\n```", "| a | b |\n|---|---||C:| a | b ||C:|---|---|");
        ok("", "");
        ok("*** ** * ` [ ](", "*** ** * ` [ ](");
        long t = System.nanoTime();
        new Tulisan(new String(new char[20000]).replace("\0", "**a "));
        ok(System.nanoTime() - t < 3e9 ? "cepat" : "LAMBAT " + (System.nanoTime() - t) / 1000000, "cepat");
        System.exit(failed);
    }
}
