package id.voriella.voriella;

import android.content.Context;
import android.webkit.MimeTypeMap;

import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ConcurrentLinkedQueue;

/** Alat untuk memberikan berkas dari ruangnya. Yang sampai hanya kartu di percakapan: menyimpan, membuka, dan membagikannya dilakukan pengguna sendiri. */
final class AsistenBerkas {
    /** Yang baru diberikannya, menunggu ditampilkan. */
    static final ConcurrentLinkedQueue<Lampiran> made = new ConcurrentLinkedQueue<>();

    private AsistenBerkas() {
    }

    static String type(String name) {
        int dot = name.lastIndexOf('.');
        String t = dot < 0 ? null : MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substring(dot + 1).toLowerCase(Locale.ROOT));
        return t == null ? "application/octet-stream" : t;
    }

    static void tools(Context c, AsistenDiri self, List<AsistenAgen.Alat> l) {
        l.add(new AsistenAgen.Alat("kirim_berkas", "Berikan satu berkas dari ruangmu kepada pengguna: gambar, PDF, dokumen, tabel, arsip, atau apa saja yang kamu buat atau ubah. Ia muncul sebagai kartu di percakapan, "
                + "dengan pilihan menyimpannya ke HP, membukanya, atau membagikannya. Pakai setiap kali hasil kerjamu berupa berkas, sebab pengguna tidak bisa melihat isi ruangmu. Periksa dulu hasilnya. "
                + "Simpan dulu di bawah " + AsistenDiri.HOME + "; folder lain tidak terjangkau. Paling besar " + (Lampiran.LARGEST >> 20) + " MB, dan paling banyak " + Lampiran.MOST + " berkas sekali menjawab: selebihnya jadikan satu arsip zip.",
                "berkas", "string", "Jalan lengkapnya, misalnya " + AsistenDiri.HOME + "/kerja/laporan.pdf. Nama berkasnya dilihat pengguna, jadi beri nama yang jelas.") {
            @Override
            String doing(JSONObject in) {
                String s = in.optString("berkas");
                return Kata.f("Mengirim {0}", Lampiran.clean(s.substring(s.lastIndexOf('/') + 1)));
            }

            @Override
            String run(JSONObject in) throws Exception {
                String s = in.getString("berkas");
                if (!s.startsWith(AsistenDiri.HOME + "/") || s.contains("/../") || s.contains("/./") || s.contains("//") || s.endsWith("/")) throw new IllegalArgumentException("Berkasnya harus di bawah " + AsistenDiri.HOME + ", ditulis dengan jalan lengkap tanpa “..”.");
                if (made.size() >= Lampiran.MOST) throw new IllegalArgumentException("Sudah " + Lampiran.MOST + " berkas. Jadikan selebihnya satu arsip zip di jawaban berikutnya.");
                File to = LampiranPilih.fresh(c);
                long n;
                try {
                    n = self.copy(s.substring(AsistenDiri.HOME.length()), to, Lampiran.LARGEST);
                } catch (IOException e) {
                    to.delete();
                    throw e;
                }
                String name = s.substring(s.lastIndexOf('/') + 1), type = type(name);
                made.add(new Lampiran(name, type, n, to, null, type.startsWith("image/") ? LampiranPilih.small(to) : null));
                return "Kartunya tampil di bawah jawabanmu (" + Lampiran.size(n) + "). Berkasnya belum tersimpan di HP: pengguna yang menyimpannya dari kartu itu.";
            }
        });
    }
}
