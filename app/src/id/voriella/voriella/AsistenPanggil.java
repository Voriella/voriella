package id.voriella.voriella;

import java.io.ByteArrayOutputStream;
import java.util.Locale;

/** Mencari namanya di suara sekitar, tanpa Android: memotong ucapan satu per satu, lalu mencocokkan teksnya. Suara yang bukan panggilan tidak disimpan. */
final class AsistenPanggil {
    private static final int STEP = AsistenDengar.RATE / 50, BEFORE = 400, QUIET = 600, MOST = 5000;

    /** Terakhir: ucapannya lebih panjang dari MOST, jadi sisanya tidak ada di potongan itu. */
    boolean cut;
    private final short[] past = new short[AsistenDengar.RATE * BEFORE / 1000];
    private final short[] step = new short[STEP];
    private int at, filled, spoken, quiet;
    private double floor = -1;
    private boolean talking, skip;  // skip: sisa ucapan yang sudah dipotong
    private final ByteArrayOutputStream said = new ByteArrayOutputStream();

    /** Menerima suara; satu ucapan utuh (PCM 16 bit) begitu selesai, atau null. */
    byte[] take(short[] pcm, int n) {
        byte[] out = null;
        for (int i = 0; i < n; i++) {
            step[filled++] = pcm[i];
            if (filled < STEP) continue;
            filled = 0;
            byte[] b = step();
            if (b != null) out = b;
        }
        return out;
    }

    private byte[] step() {
        double s = 0;
        for (short v : step) s += (double) v * v;
        double now = Math.sqrt(s / STEP);
        floor = floor < 0 ? Math.min(now, 400) : now < floor ? floor * .8 + now * .2 : floor * 1.002 + .02;
        boolean loud = now > Math.max(150, floor * 2.5);
        if (!talking) {
            for (short v : step) past[at++ % past.length] = v;
            if (!loud) {
                spoken = Math.max(0, spoken - 20);
                return null;
            }
            spoken += 20;
            if (spoken < 100) return null;
            talking = true;
            quiet = 0;
            said.reset();
            for (int i = Math.max(0, at - past.length); i < at; i++) put(past[i % past.length]);
            return null;
        }
        if (!skip) for (short v : step) put(v);
        if (loud) spoken += 20;
        quiet = loud ? 0 : quiet + 20;
        boolean end = quiet >= QUIET, full = !skip && said.size() >= MOST * AsistenDengar.RATE / 1000 * 2;
        if (!end && !full) return null;
        byte[] out = skip || spoken < 300 ? null : said.toByteArray();
        cut = full && !end;
        skip = !end;
        if (end) {
            talking = false;
            spoken = at = 0;
        }
        said.reset();
        return out;
    }

    private void put(short v) {
        said.write(v);
        said.write(v >> 8);
    }

    /** Huruf yang sering tertukar oleh pengenal ucapan disamakan. */
    private static String sound(String s) {
        return s.toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "").replaceAll("[fpbw]", "v").replace('y', 'i').replace("h", "").replace("ei", "i").replaceAll("(.)\\1+", "$1");
    }

    /** Null bila namanya tidak dipanggil; selain itu yang dikatakan sesudahnya, boleh kosong. Namanya harus di awal, paling jauh sesudah dua kata sapaan. */
    static String called(String text) {
        String[] w = text.trim().split("\\s+");
        for (int from = 0; from < Math.min(3, w.length); from++) {
            // Namanya kadang ditulis sebagai dua atau tiga kata.
            for (int n = 1; n <= 3 && from + n <= w.length; n++) {
                StringBuilder b = new StringBuilder();
                for (int i = 0; i < n; i++) b.append(w[from + i]);
                String s = sound(b.toString()).replaceFirst("^(?:e|ai|alo)(?=vor)", "");  // sapaannya menempel
                if (!s.equals("varila") && (s.length() < 5 || !s.contains("r") || !s.matches("[vo].*a") || far(s, "voriela") > 1)) continue;
                StringBuilder rest = new StringBuilder();
                for (int i = from + n; i < w.length; i++) rest.append(i > from + n ? " " : "").append(w[i]);
                return rest.toString().replaceAll("^[\\s,.!?]+", "");
            }
        }
        return null;
    }

    private static int far(String a, String b) {
        int[] d = new int[b.length() + 1];
        for (int j = 0; j < d.length; j++) d[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            int last = d[0];
            d[0] = i;
            for (int j = 1; j < d.length; j++) {
                int up = d[j];
                d[j] = Math.min(Math.min(d[j], d[j - 1]) + 1, last + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1));
                last = up;
            }
        }
        return d[b.length()];
    }
}
