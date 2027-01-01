package id.voriella.voriella;

import org.json.JSONArray;
import org.json.JSONException;

/** Yang tidak perlu Android dari pendengaran: kapan orang selesai bicara, dan teks dari keluaran suara/telinga.c. */
final class AsistenDengar {
    static final int RATE = 16000;
    /** Kata yang tidak ada di percakapan sehari-hari, supaya lebih dikenali. */
    static final String WORDS = AsistenAgen.NAME + " Docker Desktop container Postgres Redis Ubuntu snapshot email Wi-Fi";
    private static final int STEP = RATE / 50, QUIET = 1800, NEVER = 8000, MOST = 60000;

    private double floor = -1, level;
    private int inStep, spoken, quiet, all;
    private boolean begun;

    /** Menerima suara; true bila cukup: sudah bicara lalu diam 1,8 detik, 8 detik tidak bicara sama sekali, atau 60 detik. */
    boolean done(short[] pcm, int n) {
        for (int i = 0; i < n; i++) {
            level += (double) pcm[i] * pcm[i];
            if (++inStep < STEP) continue;
            double now = Math.sqrt(level / STEP);
            level = inStep = 0;
            all += 20;
            // Latar belakang: cepat turun, pelan naik, sehingga ucapan panjang tidak dianggap latar.
            floor = floor < 0 ? Math.min(now, 400) : now < floor ? floor * .8 + now * .2 : floor * 1.002 + .02;
            if (now > Math.max(150, floor * 2.5)) {
                spoken += 20;
                quiet = 0;
                if (spoken >= 200) begun = true;
            } else {
                quiet += 20;
                if (!begun && quiet >= 300) spoken = 0;  // ketukan, bukan ucapan
            }
        }
        return begun ? quiet >= QUIET || all >= MOST : all >= NEVER;
    }

    boolean heard() {
        return begun;
    }

    /** Kekerasan sekarang, 0 sampai 1, untuk layar. */
    static float loud(short[] pcm, int n) {
        double s = 0;
        for (int i = 0; i < n; i++) s += (double) pcm[i] * pcm[i];
        double db = 20 * Math.log10(Math.max(1, Math.sqrt(s / Math.max(1, n))));
        return (float) Math.max(0, Math.min(1, (db - 35) / 40));
    }

    /** Tiap baris: [{"text", "start", "end"}, ...]. */
    static String text(String lines) throws JSONException {
        StringBuilder b = new StringBuilder();
        for (String l : lines.split("\n")) {
            if (!l.startsWith("[")) continue;
            JSONArray a = new JSONArray(l);
            for (int i = 0; i < a.length(); i++) {
                String s = a.getJSONObject(i).optString("text").trim();
                if (!s.isEmpty()) b.append(b.length() == 0 ? "" : " ").append(s);
            }
        }
        // Namanya sendiri tidak ada di kosakata modelnya.
        return b.toString().replaceAll("(?i)\\b[vf]or+i+(?:l+|e+l+)a+h?\\b", AsistenAgen.NAME);
    }
}
