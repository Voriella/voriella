package id.voriella.voriella;

import android.content.ContentProvider;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.Environment;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;
import android.provider.OpenableColumns;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.util.List;

/**
 * Berkas pemberian Voriella, untuk aplikasi yang dipilih pengguna lewat Buka atau Bagikan. Tidak terbuka untuk aplikasi lain: izinnya
 * diberikan satu per satu bersama Intent-nya, dan hanya untuk membaca.
 */
public final class BerkasKirim extends ContentProvider {
    private static final String AT = "id.voriella.voriella.berkas";

    /** kept: nama dari Riwayat.file(). name: yang dilihat pengguna. */
    static Uri of(String kept, String name) {
        return new Uri.Builder().scheme(ContentResolver.SCHEME_CONTENT).authority(AT).appendPath(kept).appendPath(name).build();
    }

    /** Ke Galeri atau folder Download, di folder Voriella. Lama: jangan dari thread layar. */
    static void save(Context c, File from, String name, String type) throws IOException {
        boolean picture = type.startsWith("image/");
        ContentResolver r = c.getContentResolver();
        ContentValues v = new ContentValues();
        v.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
        v.put(MediaStore.MediaColumns.MIME_TYPE, type);
        v.put(MediaStore.MediaColumns.RELATIVE_PATH, (picture ? Environment.DIRECTORY_PICTURES : Environment.DIRECTORY_DOWNLOADS) + "/Voriella");
        v.put(MediaStore.MediaColumns.IS_PENDING, 1);
        Uri to = null;
        try {
            to = r.insert(picture ? MediaStore.Images.Media.EXTERNAL_CONTENT_URI : MediaStore.Downloads.EXTERNAL_CONTENT_URI, v);
            if (to == null) throw new IOException();
            try (OutputStream out = r.openOutputStream(to)) {
                if (out == null) throw new IOException();
                Files.copy(from.toPath(), out);
            }
            v.clear();
            v.put(MediaStore.MediaColumns.IS_PENDING, 0);
            r.update(to, v, null, null);
        } catch (IOException | RuntimeException e) {
            if (to != null) r.delete(to, null, null);
            android.util.Log.w("Voriella", "voriella: menyimpan", e);
            throw new IOException(Kata.t("Berkasnya tidak bisa disimpan. Periksa sisa penyimpanan HP."));
        }
    }

    private File file(Uri u) throws FileNotFoundException {
        List<String> p = u.getPathSegments();
        File f = p.size() == 2 ? new Riwayat(getContext().getFilesDir()).file(p.get(0)) : null;
        if (f == null || !f.isFile()) throw new FileNotFoundException();
        return f;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri u, String mode) throws FileNotFoundException {
        if (!mode.equals("r")) throw new FileNotFoundException();
        return ParcelFileDescriptor.open(file(u), ParcelFileDescriptor.MODE_READ_ONLY);
    }

    @Override
    public Cursor query(Uri u, String[] want, String where, String[] with, String order) {
        try {
            File f = file(u);
            String[] all = want == null ? new String[] {OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE} : want;
            Object[] row = new Object[all.length];
            for (int i = 0; i < all.length; i++) row[i] = OpenableColumns.DISPLAY_NAME.equals(all[i]) ? u.getLastPathSegment() : OpenableColumns.SIZE.equals(all[i]) ? (Object) f.length() : null;
            MatrixCursor c = new MatrixCursor(all, 1);
            c.addRow(row);
            return c;
        } catch (FileNotFoundException e) {
            return null;
        }
    }

    @Override
    public String getType(Uri u) {
        return AsistenBerkas.type(String.valueOf(u.getLastPathSegment()));
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Uri insert(Uri u, ContentValues v) {
        return null;
    }

    @Override
    public int delete(Uri u, String where, String[] with) {
        return 0;
    }

    @Override
    public int update(Uri u, ContentValues v, String where, String[] with) {
        return 0;
    }
}
