package id.voriella.voriella;

import android.Manifest;
import android.annotation.SuppressLint;
import android.app.KeyguardManager;
import android.app.role.RoleManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.hardware.display.DisplayManager;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.AudioTrack;
import android.media.MediaRecorder;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.provider.Settings;
import android.service.voice.VoiceInteractionService;
import android.util.Log;

import java.io.FileDescriptor;
import java.io.PrintWriter;
import java.util.ArrayDeque;
import java.util.Date;

/**
 * Asisten bawaan HP. Android menjaga layanan ini tetap hidup selama pengguna memilihnya. Bila diizinkan, ia mendengarkan namanya: potongan ucapan
 * ditulis TinyASR di HP ini juga, dicocokkan, lalu dibuang. Bunyi kosong mencegah HP membekukannya.
 */
public final class Panggilan extends VoiceInteractionService {
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static volatile Panggilan self;
    /** Voriella sedang mendengar atau berbicara sendiri: yang terdengar bukan panggilan. */
    static volatile boolean busy;

    private final ArrayDeque<String> log = new ArrayDeque<>();
    private volatile Thread ear;
    private AudioTrack awake;
    private Kawan friend;
    private long born, tick, checked, matched, spent, frozen;
    private final BroadcastReceiver power = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent i) {
            note(i.getAction().substring(i.getAction().lastIndexOf('.') + 1));
            if (Intent.ACTION_POWER_CONNECTED.equals(i.getAction())) plugged(true);
            if (Intent.ACTION_POWER_DISCONNECTED.equals(i.getAction())) plugged(false);
            again();
        }
    };

    /** Saat layar mati, kabar charger antre sampai layar selesai menyala. Perubahan layarnya sendiri sampai lebih dulu. */
    private final DisplayManager.DisplayListener wakes = new DisplayManager.DisplayListener() {
        @Override
        public void onDisplayAdded(int id) {
        }

        @Override
        public void onDisplayRemoved(int id) {
        }

        @Override
        public void onDisplayChanged(int id) {
            if (Boolean.FALSE.equals(plug)) plugged(wired());
        }
    };

    private boolean wired() {
        Intent i = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        return i != null && i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0;
    }

    private Boolean plug;

    /** Yang pertama sampai yang membuka animasinya. Keadaan saat layanan baru hidup bukan colokan baru. */
    private void plugged(boolean yes) {
        boolean fresh = yes && plug != null && !plug;
        plug = yes;
        if (!fresh) return;
        note("charger dicolok");
        IsiDayaActivity.plugged(this);
    }

    // ---- Setelan ----

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("panggilan", MODE_PRIVATE);
    }

    static boolean chosen(Context c) {
        return c.getSystemService(RoleManager.class).isRoleHeld(RoleManager.ROLE_ASSISTANT);
    }

    static boolean alive() {
        return self != null;
    }

    static boolean on(Context c) {
        return prefs(c).getBoolean("dengar", false);
    }

    /** Juga saat layar mati dan tidak mengisi daya. */
    static boolean always(Context c) {
        return prefs(c).getBoolean("selalu", false);
    }

    static void set(Context c, boolean on, boolean always) {
        prefs(c).edit().putBoolean("dengar", on).putBoolean("selalu", always).apply();
        Panggilan p = self;
        if (p != null) MAIN.post(p::again);
    }

    /** Sesuatu yang menentukan apakah karakternya terlihat mungkin berubah. */
    static void look() {
        MAIN.removeCallbacks(LOOK);
        MAIN.postDelayed(LOOK, 150);
    }

    private static final Runnable LOOK = () -> {
        Panggilan p = self;
        if (p != null) p.again();
    };
    /** Layar Voriella sendiri sedang di depan, atau tangannya sedang mengetuk layar: karakternya menyingkir. */
    static volatile boolean inside, hands;

    static void settings(Context c) {
        c.startActivity(new Intent(Settings.ACTION_VOICE_INPUT_SETTINGS));
    }

    // ---- Hidupnya ----

    @Override
    public void onReady() {
        super.onReady();
        self = this;
        born = tick = SystemClock.uptimeMillis();
        note("siap");
        IntentFilter f = new IntentFilter(Intent.ACTION_SCREEN_ON);
        f.addAction(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_POWER_CONNECTED);
        f.addAction(Intent.ACTION_POWER_DISCONNECTED);
        registerReceiver(power, f);
        plug = wired();
        getSystemService(DisplayManager.class).registerDisplayListener(wakes, MAIN);
        friend = new Kawan(this, () -> {
            busy = true;
            AsistenActivity.hush = true;
            answer("");
        });
        MAIN.post(beat);
        again();
        Widget.watch(this);
        Widget.all(this, null);
        Widget.due(getApplicationContext());
    }

    @Override
    public void onShutdown() {
        end();
        super.onShutdown();
    }

    @Override
    public void onDestroy() {
        end();
        super.onDestroy();
    }

    private void end() {
        if (self != this) return;
        self = null;
        MAIN.removeCallbacks(beat);
        unregisterReceiver(power);
        getSystemService(DisplayManager.class).unregisterDisplayListener(wakes);
        deaf();
        friend.show(false, true);
        keep(false);
    }

    @Override
    public void onConfigurationChanged(android.content.res.Configuration c) {
        super.onConfigurationChanged(c);
        if (friend != null) friend.turned();
    }

    /** Uptime tidak berjalan selagi HP tidur, jadi jeda panjang di sini berarti dibekukan. */
    private final Runnable beat = new Runnable() {
        @Override
        public void run() {
            long now = SystemClock.uptimeMillis(), gap = now - tick;
            if (gap > 12_000) {
                frozen += gap;
                note("terhenti " + gap / 1000 + " detik");
            }
            tick = now;
            MAIN.postDelayed(this, 5000);
        }
    };

    private void note(String s) {
        synchronized (log) {
            log.add(new java.text.SimpleDateFormat("dd HH.mm.ss", java.util.Locale.ROOT).format(new Date()) + " " + s);
            if (log.size() > 500) log.remove();
        }
    }

    /** dumpsys activity service id.voriella.voriella/.Panggilan. Tanpa isi ucapan. */
    @Override
    protected void dump(FileDescriptor fd, PrintWriter w, String[] args) {
        // Hanya adb dan sistem yang memegang izin DUMP. Untuk mencoba tanpa suara, dan mengukur bunyi kosong tanpa mikrofon.
        if (args != null && args.length > 0) {
            if (args[0].equals("panggil")) MAIN.post(() -> {
                busy = true;
                answer(String.join(" ", java.util.Arrays.copyOfRange(args, 1, args.length)));
            });
            if (args[0].equals("isi") && args.length > 1 && args[1].matches("\\d{1,3}")) MAIN.post(() -> IsiDayaActivity.open(this, Integer.parseInt(args[1]), args.length > 2 ? args[2] : null));
            if (args[0].equals("bunyi")) MAIN.post(() -> {
                if (ear != null) return;
                keep(awake == null);
                note(awake == null ? "bunyi kosong berhenti" : "bunyi kosong mulai");
            });
        }
        w.println("hidup " + (SystemClock.uptimeMillis() - born) / 1000 + " detik, terhenti " + frozen / 1000 + " detik, mendengar " + (ear != null) + ", karakter " + (friend != null && friend.shown()) + ", ucapan " + checked + ", dipanggil " + matched
                + ", rata-rata menulis " + (checked == 0 ? 0 : spent / checked) + " ms");
        synchronized (log) {
            for (String s : log) w.println(s);
        }
    }

    // ---- Mendengar ----

    private void again() {
        boolean lit = getSystemService(PowerManager.class).isInteractive() || getSystemService(BatteryManager.class).isCharging();
        boolean want = self == this && on(this) && (lit || always(this)) && checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED;
        boolean stands = self == this && Kawan.on(this) && Kawan.allowed(this);
        friend.show(stands && !inside && !hands, hands);
        keep(want || stands && getSystemService(PowerManager.class).isInteractive());
        if (want == (ear != null)) return;
        if (!want) {
            deaf();
            return;
        }
        ear = new Thread(this::listen, "voriella-panggilan");
        ear.start();
        note("mulai mendengar");
    }

    private void deaf() {
        if (ear != null) note("berhenti mendengar");
        ear = null;
    }

    /** Bunyi kosong, supaya HP tidak membekukannya. */
    private void keep(boolean yes) {
        if (yes == (awake != null)) return;
        if (yes) awake = AsistenPort.silence();
        else {
            awake.release();
            awake = null;
        }
    }

    @SuppressLint("MissingPermission")
    private void listen() {
        Thread me = Thread.currentThread();
        short[] b = new short[AsistenDengar.RATE / 10];
        while (ear == me) {
            if (busy) {
                SystemClock.sleep(200);
                continue;
            }
            AudioRecord r = null;
            try {
                r = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, AsistenDengar.RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, AsistenDengar.RATE * 4);
                if (r.getState() != AudioRecord.STATE_INITIALIZED) throw new IllegalStateException("mikrofon tidak terbuka");
                r.startRecording();
                AsistenPanggil cut = new AsistenPanggil();
                while (ear == me && !busy) {
                    int n = r.read(b, 0, b.length);
                    if (n <= 0) throw new IllegalStateException("mikrofon berhenti " + n);
                    byte[] said = cut.take(b, n);
                    if (said == null) continue;
                    long t = SystemClock.uptimeMillis();
                    String text = AsistenTelinga.once(this, said), rest = AsistenPanggil.called(text);
                    checked++;
                    spent += SystemClock.uptimeMillis() - t;
                    if (rest == null) continue;
                    matched++;
                    note("dipanggil, menulisnya " + (SystemClock.uptimeMillis() - t) + " ms");
                    busy = true;
                    // Yang terpotong tidak lengkap: lebih baik ditanya lagi.
                    String ask = cut.cut || rest.split("\\s+").length < 2 ? "" : rest;
                    MAIN.post(() -> answer(ask));
                }
            } catch (Exception e) {
                note("mikrofon: " + e.getMessage());
                Log.w("Voriella", "voriella: panggilan", e);
                SystemClock.sleep(5000);
            } finally {
                if (r != null) r.release();
            }
        }
    }

    private void answer(String ask) {
        if (self != this || getSystemService(KeyguardManager.class).isKeyguardLocked()) {
            note("HP terkunci");
            busy = false;
            return;
        }
        AsistenActivity.called = ask;
        showSession(new Bundle(), 0);
        MAIN.postDelayed(() -> {
            if (AsistenActivity.called == null) return;
            note("layarnya tidak terbuka");
            AsistenActivity.called = null;
            busy = false;
        }, 5000);
    }
}
