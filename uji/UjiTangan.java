package id.voriella.voriella;

import org.json.JSONArray;
import org.json.JSONObject;

public final class UjiTangan {
    static int failed;

    static void ok(String what, boolean good) {
        if (!good) {
            failed++;
            System.out.println("GAGAL " + what);
        }
    }

    static String plan(String s) throws Exception {
        try {
            return TanganAturan.plan(new JSONArray(s), 567, 1280) ? "gambar" : "tombol";
        } catch (IllegalArgumentException e) {
            return e.getMessage();
        }
    }

    public static void main(String[] a) throws Exception {
        String own = "id.voriella.voriella";
        for (String p : "co.id.bankbsi.superapp com.azure.authenticator com.gojek.gopay com.jago.digitalBanking com.nexus.crosswallet com.paypal.android.p2pmobile com.shopeepay.id com.stockbit.android id.bni.wondr id.co.bankbkemobile.digitalbank id.co.bri.bricreditcard id.co.btn.mobilebanking.android src.com.bni id.co.bri.brimo com.bca id.bmri.livin id.dana ovo.id com.google.android.apps.authenticator2 com.android.settings com.google.android.permissioncontroller com.google.android.packageinstaller com.android.systemui com.x8bit.bitwarden id.flip".split(" "))
            ok("tertutup: " + p, TanganAturan.closed(p, "x", own) != null);
        for (String p : "com.whatsapp com.google.android.youtube com.android.chrome com.gojek.app com.shopee.id com.tokopedia.tkpd com.transsion.calculator com.transsion.XOSLauncher org.telegram.messenger com.google.android.deskclock com.instagram.android com.grabtaxi.passenger com.google.android.apps.maps com.spotify.music".split(" "))
            ok("terbuka: " + p + " " + TanganAturan.closed(p, "x", own), TanganAturan.closed(p, "x", own) == null);
        ok("dari namanya", TanganAturan.closed("com.aneh", "Mandiri Banking", own) != null && TanganAturan.closed("com.aneh", "Danau Toba", own) == null);
        ok("diri sendiri", TanganAturan.closed(own, "Voriella", own) != null && TanganAturan.closed(null, "", own) != null);
        for (String s : "Kirim|Send|Bayar Sekarang|Beli|Buat Pesanan|Hapus untuk semua orang|OK|Ya|Lanjutkan|Setuju|Install|Panggil|Voice call|Posting|Simpan|Pay Rp 20.000|Ikuti|Keluar".split("\\|")) ok("ditanya: " + s, TanganAturan.risky(s, ""));
        for (String s : "Budi|7|tambah|Beranda|Pencarian|Menu|Keranjang|Tab baru|Putar|Jeda|Kembali|Chat|Obrolan lain|Bookmarks|Paypaya".split("\\|")) ok("langsung: " + s, !TanganAturan.risky(s, "") || s.equals("Paypaya"));
        ok("dari id", TanganAturan.risky("", "send_btn") && TanganAturan.risky("", "") && TanganAturan.risky("", "iv_button") && !TanganAturan.risky("", "tab_home"));
        ok("rahasia", TanganAturan.secret("Masukkan PIN", "") && TanganAturan.secret("", "et_otp") && TanganAturan.secret("Kata sandi", "") && !TanganAturan.secret("Ketik pesan", "entry") && !TanganAturan.secret("Pinjam buku", ""));
        ok("pencarian", TanganAturan.search("Cari", "") && TanganAturan.search("", "url_bar") && !TanganAturan.search("Ketik pesan", "entry"));
        ok("nama sama", TanganAturan.same("budi ", "Budi") && TanganAturan.same("Budi", "Budi Santoso, 2 pesan") && !TanganAturan.same("Budi", "Ani") && !TanganAturan.same("B", "Budi") && TanganAturan.same("", ""));
        int[] p = TanganAturan.point(283, 640, 567, 1280, 0, 0, 1080, 2436), q = TanganAturan.point(0, 0, 100, 100, 50, 200, 500, 500);
        ok("titik gambar ke layar " + p[0] + "," + p[1], p[0] == 540 && p[1] == 1218 && q[0] == 52 && q[1] == 202);
        try {
            TanganAturan.point(567, 1, 567, 1280, 0, 0, 1080, 2436);
            ok("titik di luar gambar", false);
        } catch (IllegalArgumentException e) { /* ditolak */ }
        ok("sebutan dari model", TanganAturan.risky("tombol Beli 80 permata", "") && !TanganAturan.risky("bidak putih di e2", ""));
        ok("rencana kalkulator", plan("[{\"ketuk\":\"1\"},{\"ketuk\":\"tambah\"},{\"tunggu\":100}]").equals("tombol"));
        ok("rencana gambar", plan("[{\"garis\":[[1,2],[30,40],[50,2]],\"lengkung\":true},{\"lingkaran\":[200,300,50]},{\"titik\":[5,5],\"apa\":\"kuas\"}]").equals("gambar"));
        ok("rencana berisi Kirim ditolak", plan("[{\"ketuk\":\"1\"},{\"ketuk\":\"Kirim\"}]").contains("Langkah 2") && plan("[{\"titik\":[5,5],\"apa\":\"tombol Beli\"}]").contains("ditanyakan"));
        ok("rencana salah", plan("[]").contains("1 sampai") && plan("[{}]").contains("tepat satu") && plan("[7]").contains("tepat satu") && plan("[{\"titik\":[5,5]}]").contains("namanya") && plan("[{\"garis\":[[1,2],[900,3]]}]").contains("di luar")
                && plan("[{\"garis\":[[1,2]]}]").contains("2 sampai") && plan("[{\"titik\":[1],\"apa\":\"x\"}]").contains("2 angka") && plan("[{\"tunggu\":30000}]").contains("20000") && plan("[{\"lingkaran\":[10,10,50]}]").contains("di luar"));
        int[][] c = TanganAturan.points(new JSONObject("{\"garis\":[[100,100],[200,50],[300,100]],\"lengkung\":true}"), 567, 1280);
        ok("lengkung lewat titiknya " + c.length, c.length == 17 && c[0][0] == 100 && c[8][0] == 200 && c[8][1] == 50 && c[16][0] == 300 && c[4][1] < 75);
        ok("tulisan tersembunyi dibuang", TanganAturan.clip("a\u202e\n b", 9).equals("a b"));
        System.out.println(failed == 0 ? "Tangan: lulus" : "Tangan: " + failed + " gagal");
        System.exit(failed);
    }
}
