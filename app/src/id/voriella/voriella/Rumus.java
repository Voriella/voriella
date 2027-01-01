package id.voriella.voriella;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Rumus di rancangan widget: hitungan, perbandingan, pilihan, dan beberapa fungsi. Hanya membaca data yang diberikan; tidak ada pengulangan,
 * tidak ada jalan ke luar, dan banyaknya langkah dibatasi. Tanpa Android, supaya bisa diuji.
 */
final class Rumus {
    static final Locale ID = new Locale("id", "ID");
    private static final int LONGEST = 1000, DEEPEST = 40;
    private static final Map<String, Rumus> KNOWN = new HashMap<>();

    /** Yang bisa dibaca rumus: nama lokal dulu, lalu data. */
    static final class Isi {
        final JSONObject data;
        final Map<String, Object> local = new HashMap<>();
        long now = System.currentTimeMillis();
        int steps = 400_000;

        Isi(JSONObject data) {
            this.data = data;
        }
    }

    private interface Simpul {
        Object of(Isi i);
    }

    private final Simpul root;
    /** Bergantung pada t, jadi bergerak. */
    final boolean moves;

    private Rumus(Simpul root, boolean moves) {
        this.root = root;
        this.moves = moves;
    }

    static synchronized Rumus read(String s) {
        Rumus r = KNOWN.get(s);
        if (r == null) {
            if (s.length() > LONGEST) throw new IllegalArgumentException("Rumus terlalu panjang.");
            Baca b = new Baca(s);
            Simpul n = b.choice();
            b.end();
            r = new Rumus(n, b.moves);
            if (KNOWN.size() > 3000) KNOWN.clear();
            KNOWN.put(s, r);
        }
        return r;
    }

    Object of(Isi i) {
        return root.of(i);
    }

    // ---- Nilai ----

    static Object plain(Object v) {
        if (v == null || v == JSONObject.NULL) return null;
        return v instanceof Number ? (Object) ((Number) v).doubleValue() : v;
    }

    static double number(Object v) {
        if (v instanceof Double) return (Double) v;
        if (v instanceof Number) return ((Number) v).doubleValue();
        if (v instanceof Boolean) return (Boolean) v ? 1 : 0;
        if (v instanceof String) try {
            return Double.parseDouble(((String) v).trim());
        } catch (NumberFormatException e) {
            return 0;
        }
        return 0;
    }

    static boolean yes(Object v) {
        if (v == null || v == JSONObject.NULL) return false;
        if (v instanceof Boolean) return (Boolean) v;
        if (v instanceof Number) return ((Number) v).doubleValue() != 0;
        if (v instanceof String) return !((String) v).isEmpty();
        return !(v instanceof JSONArray) || ((JSONArray) v).length() > 0;
    }

    static String digits(double d, int least, int most) {
        if (Double.isNaN(d) || Double.isInfinite(d)) return "–";
        DecimalFormat f = new DecimalFormat("#,##0", new DecimalFormatSymbols(ID));
        f.setMinimumFractionDigits(least);
        f.setMaximumFractionDigits(most);
        String s = f.format(d);
        return s.equals("-0") ? "0" : s;
    }

    static String text(Object v) {
        if (v == null || v == JSONObject.NULL) return "–";
        if (v instanceof Number) {
            double d = ((Number) v).doubleValue();
            // Tahun dan nomor tidak diberi titik; angka besar yang perlu titik memakai angka() atau rupiah().
            return d == Math.rint(d) && Math.abs(d) < 1e15 ? Long.toString((long) d) : digits(d, 0, 2);
        }
        if (v instanceof Boolean) return (Boolean) v ? "ya" : "tidak";
        return v.toString();
    }

    private static Object add(Object a, Object b) {
        return a instanceof String || b instanceof String ? (Object) (text(a) + text(b)) : number(a) + number(b);
    }

    private static boolean same(Object a, Object b) {
        if (a == null || b == null) return a == b;
        if (a instanceof String && b instanceof String || a instanceof Boolean && b instanceof Boolean) return a.equals(b);
        if (a instanceof JSONObject || a instanceof JSONArray || b instanceof JSONObject || b instanceof JSONArray) return a == b;
        return number(a) == number(b);
    }

    static Object item(Object of, Object key) {
        if (of instanceof JSONArray) {
            if (key instanceof String && !((String) key).matches("\\d+")) return null;
            return plain(((JSONArray) of).opt((int) number(key)));
        }
        return of instanceof JSONObject ? plain(((JSONObject) of).opt(key instanceof String ? (String) key : text(key))) : null;
    }

    static final List<String> OWN = Arrays.asList("t", "pi", "waktu", "hp", "langsung", "gagal", "diperbarui", "baris", "i");

    private static Object name(String n, Isi i) {
        if (n.equals("pi")) return Math.PI;
        if (i.local.containsKey(n)) return plain(i.local.get(n));
        if (i.data.has(n)) return plain(i.data.opt(n));
        if (OWN.contains(n)) throw new IllegalArgumentException(n.equals("baris") || n.equals("i") ? "“" + n + "” hanya ada di dalam grup yang diulang." : "“" + n + "” tidak ada di sini.");
        throw new IllegalArgumentException("Tidak ada data bernama “" + n + "”.");
    }

    // ---- Fungsi ----

    private static JSONArray list(Object v) {
        return v instanceof JSONArray ? (JSONArray) v : new JSONArray();
    }

    static long when(String s) {
        for (String p : new String[] {"yyyy-MM-dd HH:mm", "yyyy-MM-dd'T'HH:mm", "yyyy-MM-dd"}) try {
            SimpleDateFormat f = new SimpleDateFormat(p, Locale.ROOT);
            f.setLenient(false);
            return f.parse(s.trim()).getTime();
        } catch (java.text.ParseException ignored) {
        }
        throw new IllegalArgumentException("Tanggal “" + s + "” harus berbentuk 2027-01-25 atau 2027-01-25 08:00.");
    }

    private static long day(long ms) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(ms);
        return Math.floorDiv(ms + c.get(Calendar.ZONE_OFFSET) + c.get(Calendar.DST_OFFSET), 86_400_000L);
    }

    private static final Map<String, Integer> LEAST = new HashMap<>(), MOST = new HashMap<>();

    static {
        for (String s : ("min 1 20,max 1 20,bulat 1 2,lantai 1 1,atap 1 1,abs 1 1,sin 1 1,cos 1 1,akar 1 1,pangkat 2 2,ayun 1 1,batas 3 3,panjang 1 1,jumlah 1 2,hitung 1 2,saring 3 3,ambil 3 3,"
                + "angka 1 2,rupiah 1 1,tanggal 2 2,hari_lagi 1 1,ms 1 1,campur 3 3,besar 1 1,potong 2 2,acak 1 1").split(",")) {
            String[] p = s.split(" ");
            LEAST.put(p[0], Integer.parseInt(p[1]));
            MOST.put(p[0], Integer.parseInt(p[2]));
        }
    }

    private static Object call(String f, Object[] a, Isi i) {
        double x = a.length > 0 ? number(a[0]) : 0;
        switch (f) {
            case "min":
            case "max":
                for (Object o : a) x = f.equals("min") ? Math.min(x, number(o)) : Math.max(x, number(o));
                return x;
            case "bulat": {
                double p = Math.pow(10, a.length > 1 ? Math.max(0, Math.min(6, number(a[1]))) : 0);
                return Math.floor(x * p + .5) / p;
            }
            case "lantai": return Math.floor(x);
            case "atap": return Math.ceil(x);
            case "abs": return Math.abs(x);
            case "sin": return Math.sin(x);
            case "cos": return Math.cos(x);
            case "akar": return Math.sqrt(Math.max(0, x));
            case "pangkat": return Math.pow(x, number(a[1]));
            case "ayun": return (1 - Math.cos(2 * Math.PI * x)) / 2;
            case "batas": return Math.max(number(a[1]), Math.min(number(a[2]), x));
            case "panjang": return (double) (a[0] instanceof JSONArray ? ((JSONArray) a[0]).length() : a[0] == null ? 0 : text(a[0]).length());
            case "jumlah":
            case "hitung": {
                double sum = 0;
                JSONArray l = list(a[0]);
                i.steps -= l.length();
                for (int k = 0; k < l.length(); k++) {
                    Object v = a.length > 1 ? item(l.opt(k), text(a[1])) : plain(l.opt(k));
                    sum += f.equals("jumlah") ? number(v) : a.length == 1 || yes(v) ? 1 : 0;
                }
                return sum;
            }
            case "saring": {
                JSONArray l = list(a[0]), r = new JSONArray();
                i.steps -= l.length();
                for (int k = 0; k < l.length(); k++) if (same(item(l.opt(k), text(a[1])), a[2]) || a[2] instanceof Boolean && item(l.opt(k), text(a[1])) == null && !(Boolean) a[2]) r.put(l.opt(k));
                return r;
            }
            case "ambil": {
                JSONArray l = list(a[0]), r = new JSONArray();
                for (int k = Math.max(0, (int) number(a[1])), n = (int) number(a[2]); k < l.length() && n > 0; k++, n--) r.put(l.opt(k));
                return r;
            }
            case "angka": {
                int n = a.length > 1 ? (int) Math.max(0, Math.min(6, number(a[1]))) : 0;
                return digits(x, n, n);
            }
            case "rupiah": return (x < 0 ? "-Rp" : "Rp") + digits(Math.abs(x), 0, 0);
            case "tanggal":
                try {
                    return new SimpleDateFormat(text(a[1]), Kata.locale()).format(new Date(a[0] instanceof String ? when((String) a[0]) : (long) x));
                } catch (IllegalArgumentException e) {
                    throw new IllegalArgumentException("tanggal(): " + e.getMessage());
                }
            case "hari_lagi": return (double) (day(a[0] instanceof String ? when((String) a[0]) : (long) x) - day(i.now));
            case "ms": return (double) when(text(a[0]));
            case "campur": {
                int c = color(text(a[0])), d = color(text(a[1])), r = 0;
                double p = Math.max(0, Math.min(1, number(a[2])));
                for (int s = 0; s < 32; s += 8) r |= (int) Math.round((c >>> s & 255) + ((d >>> s & 255) - (c >>> s & 255)) * p) << s;
                return String.format(Locale.ROOT, "#%06X%02X", r & 0xFFFFFF, r >>> 24);
            }
            case "besar": return text(a[0]).toUpperCase(Kata.locale());
            case "potong": {
                String s = text(a[0]);
                int n = Math.max(1, (int) number(a[1]));
                return s.length() <= n ? s : s.substring(0, n - 1).trim() + "…";
            }
            default: {  // acak: tetap untuk angka yang sama, supaya gambarnya tidak meloncat
                long h = Double.doubleToLongBits(x) * 0x9E3779B97F4A7C15L;
                h = (h ^ h >>> 30) * 0xBF58476D1CE4E5B9L;
                h = (h ^ h >>> 27) * 0x94D049BB133111EBL;
                return ((h ^ h >>> 31) >>> 11) * 0x1.0p-53;
            }
        }
    }

    /** #RGB, #RRGGBB, atau #RRGGBBAA menjadi ARGB. */
    static int color(String s) {
        if (!s.matches("#([0-9a-fA-F]{3}|[0-9a-fA-F]{6}|[0-9a-fA-F]{8})")) throw new IllegalArgumentException("Warna “" + s + "” harus berbentuk #RRGGBB atau #RRGGBBAA.");
        String h = s.substring(1);
        if (h.length() == 3) h = "" + h.charAt(0) + h.charAt(0) + h.charAt(1) + h.charAt(1) + h.charAt(2) + h.charAt(2);
        int rgb = Integer.parseInt(h.substring(0, 6), 16);
        return (h.length() == 8 ? Integer.parseInt(h.substring(6), 16) : 255) << 24 | rgb;
    }

    // ---- Membaca tulisannya ----

    private static final class Baca {
        private final String s;
        private int at, deep;
        boolean moves;

        Baca(String s) {
            this.s = s;
        }

        private IllegalArgumentException wrong(String what) {
            return new IllegalArgumentException("Rumus “" + s + "”: " + what);
        }

        private void space() {
            while (at < s.length() && Character.isWhitespace(s.charAt(at))) at++;
        }

        private boolean eat(String x) {
            space();
            if (!s.startsWith(x, at)) return false;
            at += x.length();
            return true;
        }

        private void must(String x) {
            if (!eat(x)) throw wrong("“" + x + "” kurang di huruf ke-" + (at + 1) + ".");
        }

        void end() {
            space();
            if (at < s.length()) throw wrong("“" + s.substring(at) + "” tidak dimengerti.");
        }

        Simpul choice() {
            if (++deep > DEEPEST) throw wrong("terlalu bertumpuk.");
            Simpul a = binary(0);
            if (eat("?")) {
                Simpul c = a, y = choice();
                must(":");
                Simpul n = choice();
                a = i -> step(i) && yes(c.of(i)) ? y.of(i) : n.of(i);
            }
            deep--;
            return a;
        }

        private static boolean step(Isi i) {
            if (--i.steps < 0) throw new IllegalArgumentException("Hitungannya terlalu banyak. Kurangi ulangan atau rumusnya.");
            return true;
        }

        private static final String[][] SIGNS = {{"||"}, {"&&"}, {"==", "!=", "<=", ">=", "<", ">"}, {"+", "-"}, {"*", "/", "%"}};

        private Simpul binary(int level) {
            if (level == SIGNS.length) return one();
            Simpul a = binary(level + 1);
            for (;;) {
                String op = null;
                for (String x : SIGNS[level]) if (op == null && eat(x)) op = x;
                if (op == null) return a;
                a = join(op, a, binary(level + 1));
            }
        }

        private static Simpul join(String op, Simpul a, Simpul b) {
            switch (op) {
                case "||": return i -> step(i) && yes(a.of(i)) || yes(b.of(i));
                case "&&": return i -> step(i) && yes(a.of(i)) && yes(b.of(i));
                case "==": return i -> step(i) && same(a.of(i), b.of(i));
                case "!=": return i -> step(i) && !same(a.of(i), b.of(i));
                case "<": return i -> step(i) && number(a.of(i)) < number(b.of(i));
                case ">": return i -> step(i) && number(a.of(i)) > number(b.of(i));
                case "<=": return i -> step(i) && number(a.of(i)) <= number(b.of(i));
                case ">=": return i -> step(i) && number(a.of(i)) >= number(b.of(i));
                case "+": return i -> step(i) ? add(a.of(i), b.of(i)) : null;
                case "-": return i -> step(i) ? number(a.of(i)) - number(b.of(i)) : 0;
                case "*": return i -> step(i) ? number(a.of(i)) * number(b.of(i)) : 0;
                case "/": return i -> {
                    double d = number(b.of(i));
                    return d == 0 ? 0.0 : number(a.of(i)) / d;
                };
                default: return i -> {
                    double d = number(b.of(i)), n = number(a.of(i));
                    return d == 0 ? 0.0 : n - d * Math.floor(n / d);
                };
            }
        }

        private Simpul one() {
            if (++deep > DEEPEST) throw wrong("terlalu bertumpuk.");
            try {
                if (eat("-")) {
                    Simpul a = one();
                    return i -> -number(a.of(i));
                }
                space();
                if (!s.startsWith("!=", at) && eat("!")) {
                    Simpul a = one();
                    return i -> !yes(a.of(i));
                }
                Simpul a = first();
                for (;;) {
                    Simpul of = a;
                    if (eat("[")) {
                        Simpul k = choice();
                        must("]");
                        a = i -> step(i) ? item(of.of(i), k.of(i)) : null;
                    } else if (at < s.length() && s.charAt(at) == '.') {
                        at++;
                        String k = word();
                        a = i -> step(i) ? item(of.of(i), k) : null;
                    } else return a;
                }
            } finally {
                deep--;
            }
        }

        private String word() {
            int from = at;
            while (at < s.length() && (Character.isLetterOrDigit(s.charAt(at)) || s.charAt(at) == '_')) at++;
            if (from == at) throw wrong(at < s.length() ? "“" + s.charAt(at) + "” tidak dimengerti di huruf ke-" + (at + 1) + "." : "belum selesai.");
            return s.substring(from, at);
        }

        private Simpul first() {
            space();
            if (at >= s.length()) throw wrong("belum selesai.");
            char c = s.charAt(at);
            if (c == '(') {
                at++;
                Simpul a = choice();
                must(")");
                return a;
            }
            if (c == '\'' || c == '"') {
                int end = s.indexOf(c, at + 1);
                if (end < 0) throw wrong("tanda petiknya tidak ditutup.");
                String v = s.substring(at + 1, end);
                at = end + 1;
                return i -> v;
            }
            if (Character.isDigit(c) || c == '.' && at + 1 < s.length() && Character.isDigit(s.charAt(at + 1))) {
                int from = at;
                while (at < s.length() && (Character.isDigit(s.charAt(at)) || s.charAt(at) == '.')) at++;
                double v;
                try {
                    v = Double.parseDouble(s.substring(from, at));
                } catch (NumberFormatException e) {
                    throw wrong("“" + s.substring(from, at) + "” bukan angka.");
                }
                return i -> v;
            }
            String w = word();
            if (w.equals("true")) return i -> true;
            if (w.equals("false")) return i -> false;
            if (w.equals("null")) return i -> null;
            if (eat("(")) {
                List<Simpul> a = new ArrayList<>();
                if (!eat(")")) {
                    do a.add(choice()); while (eat(","));
                    must(")");
                }
                if (!LEAST.containsKey(w)) throw wrong("fungsi " + w + " tidak ada. Yang ada: " + String.join(", ", new java.util.TreeSet<>(LEAST.keySet())) + ".");
                if (a.size() < LEAST.get(w) || a.size() > MOST.get(w)) throw wrong(w + "() diberi " + a.size() + " isian.");
                Simpul[] all = a.toArray(new Simpul[0]);
                return i -> {
                    step(i);
                    Object[] v = new Object[all.length];
                    for (int k = 0; k < v.length; k++) v[k] = all[k].of(i);
                    return call(w, v, i);
                };
            }
            if (w.equals("t")) moves = true;
            return i -> step(i) ? name(w, i) : null;
        }
    }
}
