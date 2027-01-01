package id.voriella.voriella;

import java.util.ArrayList;
import java.util.List;

/** Jalur gambar bentuk SVG ("M0 0 L10 10 C…") menjadi garis dan lengkung kubik. Tanpa Android, supaya bisa diuji. */
final class Jalur {
    private static final int LONGEST = 8000;

    /** Tiap langkah: {jenis, angka...}. Jenis 0 pindah (x, y), 1 garis (x, y), 2 lengkung (x1, y1, x2, y2, x, y), 3 tutup. */
    final List<float[]> steps = new ArrayList<>();
    /** Kotak yang memuat semua titiknya, termasuk titik kendali. */
    float left = Float.MAX_VALUE, top = Float.MAX_VALUE, right = -Float.MAX_VALUE, bottom = -Float.MAX_VALUE;

    private final String s;
    private int at;

    Jalur(String s) {
        this.s = s;
        if (s.length() > LONGEST) throw new IllegalArgumentException("Jalur terlalu panjang.");
        read();
        if (steps.isEmpty()) throw new IllegalArgumentException("Jalur kosong.");
    }

    private void put(int kind, double... v) {
        float[] f = new float[v.length + 1];
        f[0] = kind;
        for (int i = 0; i < v.length; i++) {
            f[i + 1] = (float) v[i];
            if (i % 2 == 0) {
                left = Math.min(left, f[i + 1]);
                right = Math.max(right, f[i + 1]);
            } else {
                top = Math.min(top, f[i + 1]);
                bottom = Math.max(bottom, f[i + 1]);
            }
        }
        steps.add(f);
    }

    private void gap() {
        while (at < s.length() && (Character.isWhitespace(s.charAt(at)) || s.charAt(at) == ',')) at++;
    }

    private boolean more() {
        gap();
        return at < s.length() && (Character.isDigit(s.charAt(at)) || "+-.".indexOf(s.charAt(at)) >= 0);
    }

    private double number() {
        gap();
        int from = at;
        if (at < s.length() && "+-".indexOf(s.charAt(at)) >= 0) at++;
        boolean dot = false;
        while (at < s.length() && (Character.isDigit(s.charAt(at)) || s.charAt(at) == '.' && !dot)) dot |= s.charAt(at++) == '.';
        if (at < s.length() && (s.charAt(at) == 'e' || s.charAt(at) == 'E')) {
            at++;
            if (at < s.length() && "+-".indexOf(s.charAt(at)) >= 0) at++;
            while (at < s.length() && Character.isDigit(s.charAt(at))) at++;
        }
        try {
            return Double.parseDouble(s.substring(from, at));
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Jalur: angka diharapkan di huruf ke-" + (from + 1) + ".");
        }
    }

    /** Tanda lengkungan busur boleh menempel: "a5 5 0 01 10 0". */
    private boolean flag() {
        gap();
        if (at < s.length() && (s.charAt(at) == '0' || s.charAt(at) == '1')) return s.charAt(at++) == '1';
        throw new IllegalArgumentException("Jalur: 0 atau 1 diharapkan di huruf ke-" + (at + 1) + ".");
    }

    private void read() {
        double x = 0, y = 0, sx = 0, sy = 0, cx = 0, cy = 0;  // c: titik kendali terakhir, untuk S dan T
        char last = 0;
        for (gap(); at < s.length(); gap()) {
            char c = s.charAt(at++), up = Character.toUpperCase(c);
            if ("MLHVCSQTAZ".indexOf(up) < 0) throw new IllegalArgumentException("Jalur: “" + c + "” tidak dikenal.");
            if (steps.isEmpty() && up != 'M') throw new IllegalArgumentException("Jalur harus diawali M.");
            boolean rel = c != up;
            if (up == 'Z') {
                put(3);
                x = sx;
                y = sy;
                last = up;
                continue;
            }
            do {
                double ox = rel ? x : 0, oy = rel ? y : 0, x1, y1, x2, y2;
                switch (up) {
                    case 'M':
                        x = sx = ox + number();
                        y = sy = oy + number();
                        put(0, x, y);
                        last = 'M';
                        up = 'L';  // pasangan berikutnya garis
                        continue;
                    case 'L':
                        x = ox + number();
                        y = oy + number();
                        put(1, x, y);
                        break;
                    case 'H':
                        x = ox + number();
                        put(1, x, y);
                        break;
                    case 'V':
                        y = oy + number();
                        put(1, x, y);
                        break;
                    case 'C':
                    case 'S':
                        if (up == 'C') {
                            x1 = ox + number();
                            y1 = oy + number();
                        } else {
                            x1 = last == 'C' || last == 'S' ? 2 * x - cx : x;
                            y1 = last == 'C' || last == 'S' ? 2 * y - cy : y;
                        }
                        cx = ox + number();
                        cy = oy + number();
                        x = ox + number();
                        y = oy + number();
                        put(2, x1, y1, cx, cy, x, y);
                        break;
                    case 'Q':
                    case 'T':
                        if (up == 'Q') {
                            x1 = ox + number();
                            y1 = oy + number();
                        } else {
                            x1 = last == 'Q' || last == 'T' ? 2 * x - cx : x;
                            y1 = last == 'Q' || last == 'T' ? 2 * y - cy : y;
                        }
                        x2 = ox + number();
                        y2 = oy + number();
                        put(2, x + (x1 - x) * 2 / 3, y + (y1 - y) * 2 / 3, x2 + (x1 - x2) * 2 / 3, y2 + (y1 - y2) * 2 / 3, x2, y2);
                        cx = x1;
                        cy = y1;
                        x = x2;
                        y = y2;
                        break;
                    default: {
                        double rx = Math.abs(number()), ry = Math.abs(number()), turn = Math.toRadians(number());
                        boolean large = flag(), sweep = flag();
                        x2 = ox + number();
                        y2 = oy + number();
                        arc(x, y, rx, ry, turn, large, sweep, x2, y2);
                        x = x2;
                        y = y2;
                    }
                }
                last = up;
            } while (more());
            if (steps.size() > 2000) throw new IllegalArgumentException("Jalur terlalu rumit.");
        }
    }

    /** Busur elips menjadi lengkung kubik, menurut catatan penerapan SVG (F.6.5). */
    private void arc(double x1, double y1, double rx, double ry, double turn, boolean large, boolean sweep, double x2, double y2) {
        if (x1 == x2 && y1 == y2) return;
        if (rx == 0 || ry == 0) {
            put(1, x2, y2);
            return;
        }
        double cos = Math.cos(turn), sin = Math.sin(turn), dx = (x1 - x2) / 2, dy = (y1 - y2) / 2;
        double px = cos * dx + sin * dy, py = -sin * dx + cos * dy, big = px * px / (rx * rx) + py * py / (ry * ry);
        if (big > 1) {
            rx *= Math.sqrt(big);
            ry *= Math.sqrt(big);
        }
        double a = rx * rx * py * py + ry * ry * px * px, k = Math.sqrt(Math.max(0, (rx * rx * ry * ry - a) / a)) * (large == sweep ? -1 : 1);
        double qx = k * rx * py / ry, qy = -k * ry * px / rx, mx = cos * qx - sin * qy + (x1 + x2) / 2, my = sin * qx + cos * qy + (y1 + y2) / 2;
        double from = Math.atan2((py - qy) / ry, (px - qx) / rx), way = Math.atan2((-py - qy) / ry, (-px - qx) / rx) - from;
        if (sweep && way < 0) way += 2 * Math.PI;
        if (!sweep && way > 0) way -= 2 * Math.PI;
        int n = (int) Math.max(1, Math.ceil(Math.abs(way) / (Math.PI / 2) - 1e-9));
        double d = way / n, h = 4 / 3.0 * Math.tan(d / 4);
        for (int i = 0; i < n; i++) {
            double p = from + i * d, q = p + d;
            double ax = rx * (Math.cos(p) - h * Math.sin(p)), ay = ry * (Math.sin(p) + h * Math.cos(p)), bx = rx * (Math.cos(q) + h * Math.sin(q)), by = ry * (Math.sin(q) - h * Math.cos(q)),
                    ex = rx * Math.cos(q), ey = ry * Math.sin(q);
            boolean end = i == n - 1;
            put(2, cos * ax - sin * ay + mx, sin * ax + cos * ay + my, cos * bx - sin * by + mx, sin * bx + cos * by + my, end ? x2 : cos * ex - sin * ey + mx, end ? y2 : sin * ex + cos * ey + my);
        }
    }
}
