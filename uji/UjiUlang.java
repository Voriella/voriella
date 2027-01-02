package id.voriella.voriella;

/** Model yang tersangkut mengulang kata yang sama. */
public final class UjiUlang {
    private static int bad;

    private static void ok(String what, boolean good) {
        System.out.println((good ? "ok    " : "GAGAL ") + what);
        if (!good) bad++;
    }

    private static boolean feed(String kind, String s) {
        AsistenPi.Ulangan u = new AsistenPi.Ulangan();
        for (int i = 0; i < s.length(); i += 7) {
            String d = org.json.JSONObject.quote(s.substring(i, Math.min(s.length(), i + 7)));
            String l = kind.equals("jawaban") ? "{\"type\":\"response.function_call_arguments.delta\",\"delta\":" + d + "}"
                    : "{\"choices\":[{\"delta\":" + (kind.equals("isi") ? "{\"content\":" + d + "}" : "{\"tool_calls\":[{\"function\":{\"arguments\":" + d + "}}]}") + "}]}";
            if (u.take(("event: x\ndata: " + l + "\n\n").getBytes(java.nio.charset.StandardCharsets.UTF_8))) return true;
        }
        return false;
    }

    public static void main(String[] args) throws Exception {
        for (String k : new String[] {"jawaban", "isi", "alat"}) ok("dikenali di aliran " + k, feed(k, "echo mulai; tail -1 a " + "</dev/stdin ".repeat(400)));
        ok("yang lebih pendek dibiarkan", !feed("isi", "</dev/stdin ".repeat(120)));
        ok("garis dan spasi dibiarkan", !feed("isi", "=".repeat(9000)) && !feed("isi", " ".repeat(9000)) && !feed("isi", "- ".repeat(5000)));
        ok("base64 kosong dibiarkan", !feed("isi", "A".repeat(9000)));
        StringBuilder rows = new StringBuilder(), draw = new StringBuilder();
        for (int i = 0; i < 400; i++) {
            rows.append("INSERT INTO a VALUES (").append(i).append(", 'x');\n");
            draw.append("{\"jenis\":\"lingkaran\",\"x\":").append(i * 7 % 160).append(",\"y\":").append(i * 13 % 90).append(",\"r\":3,\"isi\":\"#FFFFFF\"},");
        }
        ok("baris data yang mirip dibiarkan", !feed("isi", rows.toString()) && !feed("alat", draw.toString()));
        java.nio.file.Path root = java.nio.file.Files.createTempDirectory("ruang"), at = root.resolve("etc/resolv.conf");
        java.nio.file.Files.createDirectories(at.getParent());
        ok("internet ruangnya: hilang dikenali", LinuxRun.lost(root.toFile()));
        java.nio.file.Files.createSymbolicLink(at, java.nio.file.Paths.get("../run/systemd/resolve/stub-resolv.conf"));
        ok("internet ruangnya: tautan rusak dikenali", LinuxRun.lost(root.toFile()));
        java.nio.file.Files.delete(at);
        java.nio.file.Files.write(at, "nameserver 127.0.0.53\n".getBytes());
        ok("internet ruangnya: layanan di dalam ruang dikenali", LinuxRun.lost(root.toFile()));
        java.nio.file.Files.write(at, LinuxRun.NAMES.getBytes());
        ok("internet ruangnya: yang benar dibiarkan", !LinuxRun.lost(root.toFile()));
        java.nio.file.Files.write(at, "# punyaku\nnameserver 9.9.9.9\n".getBytes());
        ok("internet ruangnya: pilihan pengguna dibiarkan", !LinuxRun.lost(root.toFile()));
        System.out.println(bad == 0 ? "SEMUA LULUS" : bad + " GAGAL");
        System.exit(bad == 0 ? 0 : 1);
    }
}
