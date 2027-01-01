package id.voriella.voriella;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.nio.file.Files;

/** Nama langkah dan percakapan yang disimpan. */
public final class UjiRiwayat {
    private static int bad;

    private static void ok(String what, boolean yes) {
        System.out.println((yes ? "lulus  " : "GAGAL  ") + what);
        if (!yes) bad++;
    }

    private static String sh(String c) throws Exception {
        return Langkah.what("bash", new JSONObject().put("command", c));
    }

    public static void main(String[] a) throws Exception {
        ok("keterangan yang ditulisnya sendiri", sh("# Memasang Docker\napt-get install -y docker.io").equals("Memasang Docker"));
        ok("bukan #!", sh("#!/bin/bash\nls").equals("Menjalankan perintah di ruang kerjanya"));
        ok("apt", sh("apt-get update && apt-get install -y --no-install-recommends docker.io x").equals("Memasang docker.io"));
        ok("docker pull", sh("docker pull nginx:alpine").equals("Mengunduh nginx:alpine"));
        ok("docker run", sh("docker run -d --name web -p 8080:80 nginx").equals("Menyalakan web"));
        ok("berkas", Langkah.what("read", new JSONObject().put("path", "/voriella/ingatan.md")).equals("Membaca ingatan.md"));
        ok("mcp", Langkah.what("mcp__cuaca__hari_ini", null).equals("Memakai cuaca: hari_ini"));
        ok("panjang dipotong", sh("# " + "kata ".repeat(60)).length() <= 70);
        ok("isi yang sebenarnya", Langkah.detail(new JSONObject().put("command", "ls")).equals("ls") && Langkah.detail(new JSONObject()) == null);
        ok("waktu", Langkah.time(8000).equals("0:08") && Langkah.time(221000).equals("3:41") && Langkah.time(3725000).equals("1:02:05"));
        ok("banyaknya ingatan", Langkah.count("# Pengguna\n\n- Suka kopi\n- Tinggal di mana\n---\nCatatan") == 3 && Langkah.count("") == 0);

        File d = Files.createTempDirectory("riwayat").toFile();
        Riwayat r = new Riwayat(d);
        r.save("layar-1", new JSONArray());
        ok("yang kosong tidak disimpan", r.all().isEmpty());
        for (int i = 1; i <= Riwayat.MOST + 3; i++) {
            r.save("layar-" + i, new JSONArray().put(new JSONObject().put("j", "kamu").put("isi", "Halo\n ke " + i)));
            Thread.sleep(2);
        }
        ok("paling banyak " + Riwayat.MOST + ", terbaru dulu", r.all().size() == Riwayat.MOST && r.all().get(0).optString("judul").equals("Halo ke " + (Riwayat.MOST + 3)) && r.read("layar-1") == null);
        Files.write(new File(d, "percakapan/layar-" + (Riwayat.MOST + 3) + ".json").toPath(), "{rusak".getBytes());
        ok("yang rusak dilewati", r.all().size() == Riwayat.MOST - 1 && r.read("layar-" + (Riwayat.MOST + 3)) == null);
        r.delete("layar-" + (Riwayat.MOST + 2));
        ok("dihapus", r.read("layar-" + (Riwayat.MOST + 2)) == null && r.read("layar-" + (Riwayat.MOST + 1)) != null);
        r.save("layar-9001", new JSONArray().put(new JSONObject().put("j", "kamu").put("isi", "Resep apa yang cocok?")).put(new JSONObject().put("j", "dia").put("isi", "Coba **rendang** Padang, dimasak empat jam.")));
        ok("dicari di dalam isinya, tanpa peduli huruf besar", r.find("RENDANG padang").size() == 1 && r.find("RENDANG padang").get(0).optString("cuplikan").contains("rendang Padang"));
        ok("semua katanya harus ada", r.find("rendang durian").isEmpty());
        ok("dicari di judulnya", r.find("resep").size() == 1);
        boolean refused = false;
        try {
            r.read("../layar-1");
        } catch (IllegalArgumentException e) {
            refused = true;
        }
        ok("nama lain ditolak", refused);
        r.save("layar-9002", new JSONArray().put(new JSONObject().put("j", "kamu").put("isi", "").put("lampiran", new JSONArray().put(new JSONObject().put("nama", "struk.jpg")))));
        ok("hanya lampiran: judulnya nama berkasnya", r.read("layar-9002").optString("judul").equals("struk.jpg"));
        String g = r.picture("layar-9002", new byte[] {1}), h = r.picture("layar-9002", new byte[] {2}), other = r.picture("layar-900", new byte[] {3});
        ok("gambar lampiran", !g.equals(h) && r.picture(g).length() == 1 && r.picture("../layar-9002.json") == null && r.picture("layar-9002.json") == null);
        File mine = Files.write(new File(d, "sementara").toPath(), new byte[] {4, 5}).toFile();
        String gift = r.file("layar-9002", mine);
        ok("berkas pemberian dipindahkan", !mine.exists() && r.file(gift).length() == 2 && r.file(g) == null && r.picture(gift) == null && r.file("../x.berkas") == null && r.file("layar-1.1.berkas/../../x") == null);
        r.delete("layar-9002");
        ok("berkasnya ikut terhapus", !r.file(gift).exists());
        ok("gambarnya terhapus bersama percakapannya", !r.picture(g).exists() && !r.picture(h).exists() && r.picture(other).exists());
        r.clear();
        ok("semuanya dihapus", r.all().isEmpty());
        if (bad > 0) System.exit(1);
    }
}
