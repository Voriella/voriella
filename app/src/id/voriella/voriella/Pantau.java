package id.voriella.voriella;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.Binder;
import android.os.Bundle;

/**
 * Pintu ke ruang Voriella untuk komputer yang tersambung lewat adb (skrip/ruang): `adb shell content call`. Hanya untuk adb, bukan aplikasi
 * lain, dan hanya bila pengguna mengizinkannya dari pengaturan. Yang diberikan: alamat dan token agen di dalam ruangnya, yang berganti
 * tiap kali ruang itu menyala. Kunci API tidak pernah ada di sana.
 */
public final class Pantau extends ContentProvider {
    private static final int ROOT = 0, SHELL = 2000;

    @Override
    public Bundle call(String method, String arg, Bundle extras) {
        int who = Binder.getCallingUid();
        if (who != ROOT && who != SHELL) throw new SecurityException("Hanya untuk adb.");
        Bundle b = new Bundle();
        AsistenDiri self = AsistenDiri.get(getContext());
        if (!self.watched()) b.putString("galat", "Pantauan lewat adb belum diizinkan. Buka Voriella, ketuk namanya, lalu nyalakan Pantauan dari komputer.");
        else if (method.equals("buka")) try {
            String[] at = self.watch();
            b.putString("port", at[0]);
            b.putString("token", at[1]);
        } catch (Exception e) {
            b.putString("galat", String.valueOf(e.getMessage()));
        }
        return b;
    }

    @Override
    public boolean onCreate() {
        Bahasa.begin(getContext());  // penyedia dibuat sebelum bagian lain mana pun
        return true;
    }

    @Override
    public Cursor query(Uri u, String[] p, String s, String[] a, String o) {
        return null;
    }

    @Override
    public String getType(Uri u) {
        return null;
    }

    @Override
    public Uri insert(Uri u, ContentValues v) {
        return null;
    }

    @Override
    public int delete(Uri u, String s, String[] a) {
        return 0;
    }

    @Override
    public int update(Uri u, ContentValues v, String s, String[] a) {
        return 0;
    }
}
