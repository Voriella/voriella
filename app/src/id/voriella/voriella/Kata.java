package id.voriella.voriella;

import java.util.Collections;
import java.util.Locale;
import java.util.Map;

/**
 * Bahasa aplikasi. Kuncinya kalimat Indonesia itu sendiri, jadi yang belum diterjemahkan tetap terbaca. Isinya dari satu berkas JSON tiap
 * bahasa (app/bahasa, atau buatan Voriella; lihat Bahasa). Tanpa Android, supaya bisa diuji.
 */
final class Kata {
    static final String HOME = "id";
    private static volatile Map<String, String> words = Collections.emptyMap(), spare = Collections.emptyMap();
    private static volatile String code = HOME;
    private static volatile Locale locale = new Locale("id", "ID");

    private Kata() { }

    /** spare: dipakai untuk kalimat yang tidak ada di words; Inggris untuk bahasa buatan. */
    static void use(String c, Locale l, Map<String, String> w, Map<String, String> s) {
        words = w;
        spare = s;
        locale = l;
        code = c;
    }

    static String code() {
        return code;
    }

    static Locale locale() {
        return locale;
    }

    static String t(String s) {
        if (s == null || code.equals(HOME)) return s;
        String w = words.get(s);
        if (w == null || w.isEmpty()) w = spare.get(s);
        return w == null || w.isEmpty() ? s : w;
    }

    /** {0}, {1}, … diganti isinya. Isi yang kebetulan memuat {0} tidak ikut diganti. */
    static String f(String s, Object... a) {
        s = t(s);
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '{' && i + 2 < s.length() && s.charAt(i + 2) == '}' && s.charAt(i + 1) >= '0' && s.charAt(i + 1) - '0' < a.length) {
                b.append(a[s.charAt(i + 1) - '0']);
                i += 2;
            } else b.append(c);
        }
        return b.toString();
    }
}
