package id.voriella.voriella;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/** Batas Tangan, ditentukan di sini dan bukan oleh model. Tanpa Android, supaya bisa diuji. Pola persetujuannya ditiru dari OpenUltron (Apache-2.0), kodenya tidak. */
final class TanganAturan {
    /** Bagian nama paket milik bank, dompet, investasi, penyimpan sandi, dan kode masuk. */
    private static final Pattern MONEY = Pattern.compile("bank|brimo|bibit|stockbit|bareksa|ajaib|pluang|pintu|indodax|tokocrypto|binance|coinbase|metamask|trustwallet|crosswallet|wallet|paypal|gopay|shopeepay|linkaja|kredivo|akulaku|"
            + "authenticator|authy|bitwarden|1password|onepassword|lastpass|keepass|dashlane|protonpass|totp|"
            + "(^|[._])(bri|bca|bni|btn|bsi|bjb|cimb|danamon|permata|ocbc|uob|hsbc|jago|jenius|btpn|blu|seabank|neo|allo|livin|mandiri|dana|ovo|flip|doku|sakuku|wise|revolut|otp|pay)([._]|$)");
    private static final Pattern MONEY_NAME = Pattern.compile("\\b(bank|banking|brimo|livin|m-?bca|mybca|wondr|gopay|dana|ovo|shopeepay|linkaja|paypal|wallet|dompet|authenticator|password|sandi)\\b");
    /** Tempat memberi izin dan memasang aplikasi: hanya jari pengguna. */
    private static final Pattern SYSTEM = Pattern.compile("com\\.android\\.(settings|systemui|phone|incallui)|.*(permissioncontroller|packageinstaller|managedprovisioning)|com\\.transsion\\.(settings|phonemaster|phonemanager).*");
    private static final Pattern RISKY = Pattern.compile("kirim|\\bsend|terus(kan)?\\b|forward|bagikan|\\bshare|\\bpost|posting|unggah|upload|publi[ks]|tweet|balas|reply|komentar|comment|"
            + "bayar|\\bpay|beli|\\bbuy|pesan sekarang|buat pesanan|\\border|checkout|check out|\\bco\\b|transfer|top ?up|isi saldo|tarik|langganan|subscribe|sewa|booking|\\bbook\\b|ambil pinjaman|"
            + "hapus|delete|remove|buang|bersihkan|\\bclear|kosongkan|reset|batalkan|cancel order|blokir|\\bblock|lapor|report|keluar|log ?out|sign ?out|arsip|archive|"
            + "konfirmasi|confirm|setuju|agree|accept|terima|izinkan|allow|\\bgrant|lanjut|continue|selesaikan|\\bok(e|ay)?\\b|\\bya\\b|\\byes\\b|simpan|\\bsave|submit|ajukan|daftar sekarang|sign ?up|"
            + "pasang|install|instal|copot|perbarui|\\bupdate|unduh|download|panggil|telepon|\\bcall|\\bdial|video call|ikuti|follow|undang|invite|gabung|\\bjoin|tukar|redeem|gunakan voucher|nonaktif|matikan|disable|aktifkan|enable");
    private static final Pattern SECRET = Pattern.compile("sandi|password|passcode|\\bpin\\b|\\botp\\b|\\bcvv|\\bcvc|kode (verifikasi|keamanan|otp|akses)|verification code|security code|nomor kartu|card number|\\bseed\\b|recovery phrase");
    private static final Pattern SEARCH = Pattern.compile("cari|telusur|search|\\burl|alamat web|address bar|omnibox|find");

    private TanganAturan() {
    }

    private static String low(String s) {
        return s == null ? "" : s.toLowerCase(Locale.ROOT);
    }

    static boolean money(String pack, String name) {
        return MONEY.matcher(low(pack)).find() || MONEY_NAME.matcher(low(name)).find();
    }

    /** Kenapa aplikasi ini tidak boleh dibaca dan disentuh, atau null. */
    static String closed(String pack, String name, String own) {
        if (pack == null || pack.isEmpty()) return "Aplikasi di layar tidak dikenal.";
        if (pack.equals(own)) return "Yang di depan adalah aplikasimu sendiri. Buka aplikasi yang dimaksud dengan hp_buka.";
        if (money(pack, name)) return "Aplikasi keuangan, sandi, dan kode masuk tidak boleh dibaca atau disentuh. Pengguna harus melakukannya sendiri.";
        if (SYSTEM.matcher(low(pack)).matches()) return "Setelan, izin, panggilan, dan pemasangan aplikasi hanya boleh disentuh pengguna sendiri.";
        return null;
    }

    /** label: yang terbaca; id: nama teknisnya, misalnya send_button. Yang tidak bernama sama sekali juga ditanyakan. */
    static boolean risky(String label, String id) {
        String a = low(label).trim(), b = low(id).replaceAll("[_\\-/:.]+", " ").replaceAll("\\b(btn|button|img|iv|tv|fab|view)\\b", " ").trim();
        return a.isEmpty() && b.isEmpty() || RISKY.matcher(a).find() || RISKY.matcher(b).find();
    }

    static boolean secret(String label, String id) {
        return SECRET.matcher(low(label)).find() || SECRET.matcher(low(id).replaceAll("[_\\-/:.]+", " ")).find();
    }

    /** Enter di kotak pencarian hanya mencari; di tempat lain bisa mengirim. */
    static boolean search(String label, String id) {
        return SEARCH.matcher(low(label)).find() || SEARCH.matcher(low(id).replaceAll("[_\\-/:.]+", " ")).find();
    }

    /** Titik di gambar w kali h menjadi titik di jendela. */
    static int[] point(int x, int y, int w, int h, int left, int top, int width, int height) {
        if (x < 0 || y < 0 || x >= w || y >= h) throw new IllegalArgumentException("Titik itu di luar gambar. Lebarnya " + w + " dan tingginya " + h + ".");
        return new int[] {left + (int) ((x + 0.5) * width / w), top + (int) ((y + 0.5) * height / h)};
    }

    /** Rencana diperiksa seluruhnya sebelum satu pun dijalankan. true bila ada yang memakai titik di gambar. */
    static boolean plan(JSONArray all, int w, int h) throws JSONException {
        if (all.length() == 0 || all.length() > 60) throw new IllegalArgumentException("Rencana harus 1 sampai 60 langkah.");
        boolean drawn = false;
        int wait = 0;
        for (int i = 0; i < all.length(); i++) {
            JSONObject o = all.optJSONObject(i);
            String at = "Langkah " + (i + 1) + ": ";
            int kinds = 0;
            for (String k : new String[] {"ketuk", "titik", "garis", "lingkaran", "tunggu"}) if (o != null && o.has(k)) kinds++;
            if (kinds != 1) throw new IllegalArgumentException(at + "isi tepat satu dari ketuk, titik, garis, lingkaran, atau tunggu.");
            String what = o.optString("ketuk", o.optString("apa"));
            if (o.has("ketuk") && what.trim().isEmpty() || o.has("titik") && what.trim().isEmpty()) throw new IllegalArgumentException(at + "namanya belum ditulis.");
            if (!what.isEmpty() && risky(what, "")) throw new IllegalArgumentException(at + "“" + what + "” harus ditanyakan ke pengguna. Keluarkan dari rencana, lalu jalankan sendiri dengan hp_ketuk atau hp_titik.");
            if (o.has("tunggu")) {
                int t = o.optInt("tunggu", -1);
                wait += t;
                if (t < 0 || wait > 20000) throw new IllegalArgumentException(at + "menunggu paling lama 20000 milidetik seluruhnya.");
            }
            if (o.has("ketuk") || o.has("tunggu")) continue;
            if (w == 0) throw new IllegalArgumentException("Lihat gambarnya dulu dengan hp_lihat.");
            drawn = true;
            try {
                points(o, w, h);
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException(at + e.getMessage());
            }
        }
        return drawn;
    }

    /** Titik-titik satu sentuhan, dalam piksel gambar. */
    static int[][] points(JSONObject o, int w, int h) throws JSONException {
        List<double[]> p = new ArrayList<>();
        if (o.has("titik")) p.add(pair(o.optJSONArray("titik"), 2));
        else if (o.has("lingkaran")) {
            double[] c = pair(o.optJSONArray("lingkaran"), 3);
            if (c[2] < 1) throw new IllegalArgumentException("Jari-jarinya terlalu kecil.");
            for (int i = 0; i <= 48; i++) p.add(new double[] {c[0] + c[2] * Math.cos(i * Math.PI / 24), c[1] + c[2] * Math.sin(i * Math.PI / 24)});
        } else {
            JSONArray a = o.optJSONArray("garis");
            if (a == null || a.length() < 2 || a.length() > 200) throw new IllegalArgumentException("Garis perlu 2 sampai 200 titik.");
            for (int i = 0; i < a.length(); i++) p.add(pair(a.optJSONArray(i), 2));
            if (o.optBoolean("lengkung") && p.size() > 2) p = smooth(p, w, h);
        }
        int[][] out = new int[p.size()][];
        for (int i = 0; i < out.length; i++) {
            out[i] = new int[] {(int) Math.round(p.get(i)[0]), (int) Math.round(p.get(i)[1])};
            if (out[i][0] < 0 || out[i][1] < 0 || out[i][0] >= w || out[i][1] >= h) throw new IllegalArgumentException("Titik " + out[i][0] + "," + out[i][1] + " di luar gambar. Lebarnya " + w + " dan tingginya " + h + ".");
        }
        return out;
    }

    private static double[] pair(JSONArray a, int n) {
        if (a == null || a.length() != n) throw new IllegalArgumentException("Koordinatnya harus " + n + " angka.");
        double[] d = new double[n];
        for (int i = 0; i < n; i++) if (Double.isNaN(d[i] = a.optDouble(i))) throw new IllegalArgumentException("Koordinatnya harus angka.");
        return d;
    }

    /** Kurva Catmull-Rom yang melewati semua titiknya. */
    private static List<double[]> smooth(List<double[]> p, int w, int h) {
        List<double[]> out = new ArrayList<>();
        int n = p.size();
        boolean loop = p.get(0)[0] == p.get(n - 1)[0] && p.get(0)[1] == p.get(n - 1)[1];
        for (int i = 0; i < n - 1; i++) {
            double[] a = p.get(i > 0 ? i - 1 : loop ? n - 2 : 0), b = p.get(i), c = p.get(i + 1), d = p.get(i + 2 < n ? i + 2 : loop ? 1 : n - 1);
            for (int k = 0; k < 8; k++) {
                double t = k / 8.0;
                double[] q = new double[2];
                for (int j = 0; j < 2; j++) q[j] = Math.max(0, Math.min((j == 0 ? w : h) - 1, 0.5 * (2 * b[j] + (c[j] - a[j]) * t + (2 * a[j] - 5 * b[j] + 4 * c[j] - d[j]) * t * t + (3 * b[j] - a[j] - 3 * c[j] + d[j]) * t * t * t)));
                out.add(k == 0 ? b : q);
            }
        }
        out.add(p.get(n - 1));
        return out;
    }

    static String clip(CharSequence s, int most) {
        if (s == null) return "";
        String t = s.toString().replaceAll("[\\s\\u200b-\\u200f\\u2028-\\u202e\\u2066-\\u2069]+", " ").trim();
        return t.length() <= most ? t : t.substring(0, most) + "…";
    }

    /** Yang disebut model harus sama dengan yang ada: nomor saja mudah tertukar saat layar berubah. */
    static boolean same(String said, String there) {
        String a = clip(low(said), 200).replace("…", ""), b = clip(low(there), 200).replace("…", "");
        return a.equals(b) || a.length() >= 3 && b.startsWith(a);
    }
}
