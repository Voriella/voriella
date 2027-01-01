package id.voriella.voriella;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Jawaban model yang memakai Markdown, menjadi tulisan biasa dan bagian yang ditebalkan. Tanda yang belum ditutup dibiarkan. Tanpa Android, supaya bisa diuji. */
final class Tulisan {
    static final int BOLD = 0, ITALIC = 1, CODE = 2;

    final StringBuilder text = new StringBuilder();
    /** {jenis, awal, akhir} */
    final List<int[]> parts = new ArrayList<>();

    private static final Pattern HEAD = Pattern.compile("#{1,6}\\s+(.*?)\\s*#*"), ITEM = Pattern.compile("(\\s*)[-*+]\\s+(.*)"), RULE = Pattern.compile("\\s*([-*_])(\\s*\\1){2,}\\s*"),
            FENCE = Pattern.compile("\\s*(```|~~~).*"), LINK = Pattern.compile("\\[([^\\[\\]\\n]+)\\]\\(([^()\\s]+)\\)"),
            TABLE = Pattern.compile("\\s*\\|?\\s*:?-+:?\\s*(\\|\\s*:?-+:?\\s*)+\\|?\\s*");

    Tulisan(String s) {
        String[] lines = s.split("\n", -1);
        boolean code = false, first = true;
        for (int i = 0; i < lines.length; i++) {
            String l = lines[i];
            if (FENCE.matcher(l).matches()) {
                code = !code;
                continue;
            }
            if (!first) text.append('\n');
            first = false;
            int from = text.length();
            Matcher m;
            if (code) {
                text.append(l);
                part(CODE, from);
            } else if (l.indexOf('|') >= 0 && i + 1 < lines.length && TABLE.matcher(lines[i + 1]).matches()) {
                String[] head = cells(l);
                int at = i + 2;
                for (; at < lines.length && lines[at].indexOf('|') >= 0; at++) {
                    if (at > i + 2) text.append('\n');
                    row(head, cells(lines[at]));
                }
                if (at == i + 2) inline(String.join(", ", head));
                i = at - 1;
            } else if (RULE.matcher(l).matches()) {
                text.append("———");
            } else if ((m = HEAD.matcher(l)).matches()) {
                inline(m.group(1));
                part(BOLD, from);
            } else if ((m = ITEM.matcher(l)).matches()) {
                text.append(m.group(1)).append("• ");
                inline(m.group(2));
            } else inline(l);
        }
    }

    private static String[] cells(String l) {
        String[] c = l.trim().replaceFirst("^\\|", "").replaceFirst("(?<!\\\\)\\|$", "").split("(?<!\\\\)\\|", -1);
        for (int i = 0; i < c.length; i++) c[i] = c[i].trim().replace("\\|", "|");
        return c;
    }

    /** Tabel tidak muat di layar HP: tiap barisnya menjadi satu butir. Judul kolom ditulis bila isinya lebih dari satu. */
    private void row(String[] head, String[] c) {
        text.append("• ");
        int from = text.length();
        inline(c[0]);
        part(BOLD, from);
        boolean any = text.length() > from, value = false;
        for (int i = 1; i < c.length; i++) {
            if (c[i].isEmpty()) continue;
            if (any) text.append(value ? "; " : ": ");
            any = value = true;
            if (head.length > 2 && i < head.length && !head[i].isEmpty()) {
                inline(head[i]);
                text.append(' ');
            }
            inline(c[i]);
        }
    }

    private void part(int kind, int from) {
        if (text.length() > from) parts.add(new int[] {kind, from, text.length()});
    }

    private void inline(String s) {
        boolean bold = true, italic = true;  // tidak ada penutup dari sini berarti juga tidak ada dari tempat sesudahnya
        for (int i = 0; i < s.length(); ) {
            char c = s.charAt(i);
            int from = text.length(), end;
            if (c == '\\' && i + 1 < s.length() && "\\`*_[]#-".indexOf(s.charAt(i + 1)) >= 0) {
                text.append(s.charAt(i + 1));
                i += 2;
            } else if (c == '`' && (end = s.indexOf('`', i + 1)) > i + 1) {
                text.append(s, i + 1, end);
                part(CODE, from);
                i = end + 1;
            } else if (bold && s.startsWith("**", i) && (bold = (end = close(s, i, "**")) != NONE) && end > 0) {
                inline(s.substring(i + 2, end));
                part(BOLD, from);
                i = end + 2;
            } else if (italic && c == '*' && !s.startsWith("**", i) && (italic = (end = close(s, i, "*")) != NONE) && end > 0) {
                inline(s.substring(i + 1, end));
                part(ITALIC, from);
                i = end + 1;
            } else if (c == '[') {
                Matcher m = LINK.matcher(s).region(i, s.length());
                if (m.lookingAt()) {
                    // Alamatnya selalu terlihat: tulisan tautan bisa menyebut tempat lain.
                    String to = m.group(2);
                    inline(m.group(1));
                    if (!m.group(1).equals(to)) text.append(" (").append(to).append(')');
                    i = m.end();
                } else {
                    text.append(c);
                    i++;
                }
            } else {
                text.append(c);
                i++;
            }
        }
    }

    private static final int NONE = -2;

    /** Penutupnya, -1 bila ini bukan pembuka, atau NONE. Bukan perkalian: 2 * 3 * 4 dan 2**3 dibiarkan. */
    private static int close(String s, int at, String mark) {
        int in = at + mark.length();
        if (at > 0 && Character.isLetterOrDigit(s.charAt(at - 1)) || in >= s.length() || Character.isWhitespace(s.charAt(in))) return -1;
        for (int e = in; (e = s.indexOf(mark, e)) >= 0; e++) {
            boolean twin = mark.length() == 1 && (e + 1 < s.length() && s.charAt(e + 1) == '*' || s.charAt(e - 1) == '*');
            if (e > in && !Character.isWhitespace(s.charAt(e - 1)) && !twin) {
                while (mark.length() == 2 && e + 2 < s.length() && s.charAt(e + 2) == '*') e++;
                return e;
            }
        }
        return NONE;
    }
}
