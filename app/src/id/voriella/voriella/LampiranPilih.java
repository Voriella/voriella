package id.voriella.voriella;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ImageDecoder;
import android.net.Uri;
import android.provider.OpenableColumns;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;

/** Menyalin yang dipilih pengguna di pemilih berkas HP ke aplikasi ini. Tanpa izin penyimpanan: yang terbaca hanya yang dipilihnya. */
final class LampiranPilih {
    /** Sisi terpanjang yang dikirim ke model, dan yang tampil di percakapan. */
    private static final int SEEN = 1568, SHOWN = 640;

    private LampiranPilih() {
    }

    private static File dir(Context c) {
        return new File(c.getCacheDir(), "lampiran");
    }

    /** Yang tidak jadi dikirim, sesudah sehari. */
    static void sweep(Context c) {
        File[] f = dir(c).listFiles();
        if (f != null) for (File x : f) if (x.lastModified() < System.currentTimeMillis() - 86_400_000L) x.delete();
    }

    /** Berkas sementara yang masih kosong. */
    static File fresh(Context c) throws IOException {
        dir(c).mkdirs();
        return File.createTempFile("lampiran", null, dir(c));
    }

    /** Gambar kecilnya untuk percakapan, atau null bila HP tidak mengenalnya. */
    static byte[] small(File f) {
        try {
            Bitmap b = decode(f, SHOWN);
            byte[] j = jpeg(b, SHOWN, 80);
            b.recycle();
            return j;
        } catch (IOException | RuntimeException | OutOfMemoryError e) {
            return null;
        }
    }

    private static Bitmap decode(File f, int side) throws IOException {
        return ImageDecoder.decodeBitmap(ImageDecoder.createSource(f), (d, i, s) -> {
            int w = i.getSize().getWidth(), h = i.getSize().getHeight();
            float k = Math.min(1f, (float) side / Math.max(w, h));
            d.setTargetSize(Math.max(1, Math.round(w * k)), Math.max(1, Math.round(h * k)));
            d.setAllocator(ImageDecoder.ALLOCATOR_SOFTWARE);
        });
    }

    /** Lama: jangan dari thread layar. */
    static Lampiran read(Context c, Uri u) throws IOException {
        // Pemilihnya aplikasi lain: ia tidak boleh menunjuk berkas milik aplikasi ini sendiri, misalnya kunci API.
        String who = u.getAuthority();
        if (!ContentResolver.SCHEME_CONTENT.equals(u.getScheme()) || who == null || who.substring(who.indexOf('@') + 1).startsWith(c.getPackageName())) throw new IOException(Kata.t("Berkas itu tidak bisa dibuka."));
        ContentResolver r = c.getContentResolver();
        String name = null, type = r.getType(u);
        try (Cursor q = r.query(u, new String[] {OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (q != null && q.moveToFirst()) name = q.getString(0);
        } catch (RuntimeException ignored) {
            // tanpa nama pun masih bisa dibaca
        }
        File to = fresh(c);
        long n = 0;
        try (InputStream in = r.openInputStream(u); OutputStream out = new FileOutputStream(to)) {
            if (in == null) throw new IOException();
            byte[] b = new byte[1 << 16];
            for (int k; (k = in.read(b)) > 0; ) {
                n += k;
                if (n > Lampiran.LARGEST) break;
                out.write(b, 0, k);
            }
        } catch (IOException | RuntimeException e) {
            to.delete();
            throw new IOException(Kata.t("Berkas itu tidak bisa dibuka."));
        }
        if (n == 0 || n > Lampiran.LARGEST) {
            to.delete();
            throw new IOException(n == 0 ? Kata.t("Berkas itu kosong.") : Kata.f("Berkas itu terlalu besar. Paling besar {0} MB.", Lampiran.LARGEST >> 20));
        }
        byte[] picture = null, small = null;
        if (type != null && type.startsWith("image/") && !type.contains("svg")) try {
            Bitmap b = decode(to, SEEN);
            picture = jpeg(b, SEEN, 85);
            small = jpeg(b, SHOWN, 80);
            b.recycle();
        } catch (IOException | RuntimeException | OutOfMemoryError e) {
            picture = small = null;  // rusak atau tidak dikenal HP: tetap dikirim sebagai berkas
        }
        return new Lampiran(name, type, n, to, picture, small);
    }

    /** Yang tembus pandang diberi dasar putih. */
    private static byte[] jpeg(Bitmap b, int side, int good) {
        float k = Math.min(1f, (float) side / Math.max(b.getWidth(), b.getHeight()));
        int w = Math.max(1, Math.round(b.getWidth() * k)), h = Math.max(1, Math.round(b.getHeight() * k));
        Bitmap flat = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas on = new Canvas(flat);
        on.drawColor(Color.WHITE);
        on.drawBitmap(b, null, new android.graphics.Rect(0, 0, w, h), new android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        flat.compress(Bitmap.CompressFormat.JPEG, good, out);
        flat.recycle();
        return out.toByteArray();
    }
}
