package id.voriella.voriella;

import android.app.Activity;
import android.app.AppComponentFactory;
import android.app.Application;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.ContentProvider;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.os.Build;
import android.os.SystemClock;
import android.util.Log;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Yang pertama dijalankan Android: memilih kode mana yang dipakai, bawaan atau satu titik di pohon evolusi (Pohon).
 * Kelas ini selalu dari APK yang asli dan sengaja tidak memakai kelas lain (dari Pohon hanya tetapannya, yang disalin saat dikompilasi), supaya jalan pulangnya tidak bisa ikut rusak.
 */
public final class Pabrik extends AppComponentFactory {
    private static final String GOES = ":ganti";
    private static final Pattern ID = Pattern.compile("([0-9]{1,6}) ([0-9]{1,6})");
    private static final int SOON = 20_000;

    private final ClassLoader own = Pabrik.class.getClassLoader();

    @Override
    public ClassLoader instantiateClassLoader(ClassLoader cl, ApplicationInfo info) {
        System.setProperty(Pohon.RUNS, "");
        if (Build.VERSION.SDK_INT < 30 || String.valueOf(Application.getProcessName()).endsWith(GOES)) return cl;
        File dir = new File(info.dataDir, "files/" + Pohon.AT), active = new File(dir, Pohon.ACTIVE), falls = new File(dir, Pohon.FALLS);
        try {
            if (!active.isFile()) return cl;
            String now = read(active);
            Matcher m = ID.matcher(now);
            File code = m.matches() ? new File(dir, m.group(1) + "-" + m.group(2) + ".zip") : null;
            if (code == null || !code.isFile() || falls.length() >= 2) {
                Files.write(new File(dir, Pohon.FAILED).toPath(), now.getBytes(StandardCharsets.UTF_8));
                active.delete();
                falls.delete();
                return cl;
            }
            watch(falls);
            ClassLoader l = new dalvik.system.PathClassLoader(code.getPath(), info.nativeLibraryDir, cl.getParent());
            l.loadClass("id.voriella.voriella.Aplikasi");
            System.setProperty(Pohon.RUNS, now);
            return l;
        } catch (IOException | ClassNotFoundException | RuntimeException | LinkageError e) {
            Log.w("Voriella", "voriella: titik evolusi", e);
            fell(falls);
            return cl;
        }
    }

    private static String read(File f) throws IOException {
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8).trim();
    }

    /** Satu bait tiap kali jatuh tak lama sesudah menyala. Dua kali berturut-turut: kembali ke yang asli. */
    private static void fell(File falls) {
        try (java.io.FileOutputStream o = new java.io.FileOutputStream(falls, true)) {
            o.write('x');
        } catch (IOException ignored) {
        }
    }

    private File falls;
    private volatile long since;  // prosesnya menyala, atau layar terakhir dibuka

    private void watch(File f) {
        falls = f;
        since = SystemClock.elapsedRealtime();
        Thread.UncaughtExceptionHandler next = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
            if (SystemClock.elapsedRealtime() - since < SOON) fell(f);
            if (next != null) next.uncaughtException(t, e);
        });
    }

    /** Hanya layar yang bertahan yang menghapus hitungannya: di latar, prosesnya dihidupkan Android lagi tanpa layar. */
    private void opened() {
        if (falls == null) return;
        long at = SystemClock.elapsedRealtime();
        since = at;
        Thread calm = new Thread(() -> {
            SystemClock.sleep(SOON);
            if (since == at) falls.delete();
        }, "voriella-pabrik");
        calm.setDaemon(true);
        calm.start();
    }

    // Komponen yang baru ada di APK-nya dan belum ada di kode evolusi yang lebih lama.

    @Override
    public Activity instantiateActivity(ClassLoader cl, String name, Intent i) throws InstantiationException, IllegalAccessException, ClassNotFoundException {
        opened();
        try {
            return super.instantiateActivity(cl, name, i);
        } catch (ClassNotFoundException e) {
            return super.instantiateActivity(own, name, i);
        }
    }

    @Override
    public Service instantiateService(ClassLoader cl, String name, Intent i) throws InstantiationException, IllegalAccessException, ClassNotFoundException {
        try {
            return super.instantiateService(cl, name, i);
        } catch (ClassNotFoundException e) {
            return super.instantiateService(own, name, i);
        }
    }

    @Override
    public BroadcastReceiver instantiateReceiver(ClassLoader cl, String name, Intent i) throws InstantiationException, IllegalAccessException, ClassNotFoundException {
        try {
            return super.instantiateReceiver(cl, name, i);
        } catch (ClassNotFoundException e) {
            return super.instantiateReceiver(own, name, i);
        }
    }

    @Override
    public ContentProvider instantiateProvider(ClassLoader cl, String name) throws InstantiationException, IllegalAccessException, ClassNotFoundException {
        try {
            return super.instantiateProvider(cl, name);
        } catch (ClassNotFoundException e) {
            return super.instantiateProvider(own, name);
        }
    }
}
