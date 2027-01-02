package id.voriella.voriella;

import android.Manifest;
import android.app.Activity;
import android.content.Context;
import android.content.pm.PackageManager;
import android.location.Address;
import android.location.Geocoder;
import android.location.GnssStatus;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import org.json.JSONObject;

import java.io.IOException;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/** Lokasi HP, hanya saat diminta dan hanya sesudah pengguna mengizinkan di kartu: selagi aplikasinya di depan, atau saat tombol widgetnya diketuk (WidgetLokasi). Tidak ada yang dicatat. */
final class AsistenLokasi extends AsistenAgen.Alat {
    static final int ASK = 41;
    private static final int LONG = 25_000, GOOD = 25;
    private static volatile CountDownLatch answer;

    private final Activity a;

    AsistenLokasi(Activity a) {
        super("lokasi", "Lokasi HP sekarang dari GPS dan jaringan: koordinat, ketelitian, alamat bila ada, ketinggian, kecepatan, arah, dan satelit yang terlihat. Bisa makan waktu 25 detik. "
                + "Pakai hanya bila permintaan pengguna memang membutuhkan lokasinya; jangan mengirim atau mencatatnya ke tempat lain tanpa diminta.");
        this.a = a;
    }

    @Override
    String asks(JSONObject in) {
        return Kata.t("Lihat lokasi HP sekarang?\n\nLokasinya dikirim ke layanan AI yang kamu pakai.");
    }

    @Override
    String verb(JSONObject in) {
        return "Izinkan";
    }

    @Override
    String doing(JSONObject in) {
        return Kata.t("Mencari lokasi HP");
    }

    /** Dari onRequestPermissionsResult. */
    static void answered() {
        CountDownLatch l = answer;
        if (l != null) l.countDown();
    }

    private boolean may(String what) {
        return a.checkSelfPermission(what) == PackageManager.PERMISSION_GRANTED;
    }

    @Override
    String run(JSONObject in) throws Exception {
        if (!may(Manifest.permission.ACCESS_COARSE_LOCATION)) {
            CountDownLatch l = answer = new CountDownLatch(1);
            a.runOnUiThread(() -> a.requestPermissions(new String[] {Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION}, ASK));
            l.await(90, TimeUnit.SECONDS);
            answer = null;
            if (!may(Manifest.permission.ACCESS_COARSE_LOCATION))
                throw new IOException("Izin lokasi belum diberikan. Pengguna bisa memberikannya di Setelan HP, Aplikasi, " + AsistenAgen.NAME + ", Izin, Lokasi.");
        }
        int[] sats = {-1, 0};
        boolean fine = may(Manifest.permission.ACCESS_FINE_LOCATION);
        Location l = find(a, sats, LONG);
        String sky = sats[0] < 0 ? "" : "\nSatelit terlihat " + sats[0] + ", dipakai " + sats[1];
        if (l == null) throw new IOException("Lokasi belum didapat. Di dalam gedung GPS sering tidak menangkap satelit; coba di dekat jendela atau di luar." + sky.replace("\n", " "));
        return tell(a, l) + sky + (fine ? "" : "\nPengguna hanya mengizinkan lokasi perkiraan.");
    }

    static boolean allowed(Context c) {
        return c.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED;
    }

    /** Untuk program di ruangnya, sesudah tombol widget diketuk. */
    static JSONObject given(Location l) throws org.json.JSONException {
        JSONObject o = new JSONObject().put("lintang", l.getLatitude()).put("bujur", l.getLongitude())
                .put("umur", Math.max(0, (SystemClock.elapsedRealtimeNanos() - l.getElapsedRealtimeNanos()) / 1_000_000_000L));
        if (l.hasAccuracy()) o.put("ketelitian", Math.round(l.getAccuracy()));
        if (l.hasSpeed()) o.put("kecepatan", Math.round(l.getSpeed() * 36) / 10d);
        if (l.hasBearing() && l.hasSpeed() && l.getSpeed() > 0.5) o.put("arah", Math.round(l.getBearing()));
        return o;
    }

    /** most: milidetik paling lama. sats: satelit yang terlihat dan yang dipakai. Null: tidak didapat. Izinnya sudah ada. */
    static Location find(Context a, int[] sats, int most) throws IOException, InterruptedException {
        boolean fine = a.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED;
        LocationManager m = a.getSystemService(LocationManager.class);
        if (!m.isLocationEnabled()) throw new IOException("Lokasi HP sedang dimatikan. Minta pengguna menyalakannya di panel setelan cepat.");

        Location[] best = new Location[1];
        CountDownLatch good = new CountDownLatch(1);
        LocationListener hear = new LocationListener() {
            @Override
            public void onLocationChanged(Location l) {
                synchronized (best) {
                    if (best[0] == null || !l.hasAccuracy() || l.getAccuracy() <= best[0].getAccuracy()) best[0] = l;
                }
                if (l.hasAccuracy() && l.getAccuracy() <= GOOD) good.countDown();
            }

            @Override
            public void onProviderEnabled(String p) {
            }

            @Override
            public void onProviderDisabled(String p) {
            }

            @Override
            public void onStatusChanged(String p, int s, Bundle b) {  // di Android 10 belum ada bawaannya
            }
        };
        GnssStatus.Callback sky = new GnssStatus.Callback() {
            @Override
            public void onSatelliteStatusChanged(GnssStatus s) {
                int used = 0;
                for (int i = 0; i < s.getSatelliteCount(); i++) if (s.usedInFix(i)) used++;
                sats[0] = s.getSatelliteCount();
                sats[1] = used;
            }
        };
        List<String> from = m.getProviders(true);
        from.remove(LocationManager.PASSIVE_PROVIDER);
        if (!fine) from.remove(LocationManager.GPS_PROVIDER);
        try {
            for (String p : from) m.requestLocationUpdates(p, 500, 0, hear, Looper.getMainLooper());
            if (fine) m.registerGnssStatusCallback(sky, new Handler(Looper.getMainLooper()));
            good.await(most, TimeUnit.MILLISECONDS);
        } finally {
            m.removeUpdates(hear);
            if (fine) m.unregisterGnssStatusCallback(sky);
        }
        Location l;
        synchronized (best) {
            l = best[0];
        }
        if (l == null) for (String p : from) {
            Location old = m.getLastKnownLocation(p);
            if (old != null && (l == null || old.getElapsedRealtimeNanos() > l.getElapsedRealtimeNanos())) l = old;
        }
        return l;
    }

    private static String tell(Context c, Location l) {
        long age = Math.max(0, (SystemClock.elapsedRealtimeNanos() - l.getElapsedRealtimeNanos()) / 1_000_000_000L);
        StringBuilder s = new StringBuilder(String.format(Locale.ROOT, "Koordinat %.6f, %.6f", l.getLatitude(), l.getLongitude()));
        if (l.hasAccuracy()) s.append("\nKetelitian ±").append(Math.round(l.getAccuracy())).append(" m");
        s.append("\nSumber ").append(l.getProvider()).append(age < 60 ? ", baru saja" : ", lokasi lama dari " + age / 60 + " menit lalu");
        if (l.hasAltitude()) s.append("\nKetinggian ").append(Math.round(l.getAltitude())).append(" m (terhadap elipsoid, bisa beda puluhan meter dari permukaan laut)");
        if (l.hasSpeed()) s.append(String.format(Locale.ROOT, "\nKecepatan %.1f km/jam", l.getSpeed() * 3.6));
        if (l.hasBearing() && l.hasSpeed() && l.getSpeed() > 0.5) s.append("\nArah ").append(Math.round(l.getBearing())).append("° dari utara");
        if (Geocoder.isPresent()) try {
            List<Address> at = new Geocoder(c, new Locale("id")).getFromLocation(l.getLatitude(), l.getLongitude(), 1);
            if (at != null && !at.isEmpty() && at.get(0).getAddressLine(0) != null) s.append("\nAlamat perkiraan ").append(at.get(0).getAddressLine(0));
        } catch (IOException | IllegalArgumentException ignored) {
            // tanpa internet: koordinatnya sudah cukup
        }
        return s.append("\nPeta https://www.openstreetmap.org/?mlat=").append(String.format(Locale.ROOT, "%.5f&mlon=%.5f", l.getLatitude(), l.getLongitude())).append("#map=17").toString();
    }
}
