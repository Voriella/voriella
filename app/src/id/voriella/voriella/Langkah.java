package id.voriella.voriella;

import org.json.JSONObject;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Nama yang bisa dibaca untuk yang dikerjakannya di ruangnya sendiri. Tanpa Android, supaya bisa diuji. */
final class Langkah {
    private static final int LONGEST = 70;
    private static final Pattern NOTE = Pattern.compile("^\\s*#(?!!)\\s*(.+)"),
            INSTALL = Pattern.compile("\\bapt(?:-get)?\\s+(?:-\\S+\\s+)*install\\s+(?:-\\S+\\s+)*([a-z0-9][a-z0-9.+-]*)"),
            PULL = Pattern.compile("\\bdocker\\s+pull\\s+(?:-\\S+\\s+)*([\\w./:-]+)"), RUN = Pattern.compile("\\bdocker\\s+run\\b.*?--name[ =]([\\w.-]+)", Pattern.DOTALL);

    private Langkah() { }

    static String what(String tool, JSONObject in) {
        if (tool.startsWith("mcp__")) return cut(Kata.f("Memakai {0}", tool.substring(5).replace("__", ": ")));
        String file = in == null ? "" : in.optString("path");
        file = file.substring(file.lastIndexOf('/') + 1);
        switch (tool) {
            case "bash":
                return command(in == null ? "" : in.optString("command"));
            case "read":
                return cut(Kata.f("Membaca {0}", file));
            case "write":
                return cut(Kata.f("Menulis {0}", file));
            case "edit":
                return cut(Kata.f("Mengubah {0}", file));
            default:
                return cut(Kata.f("Memakai {0}", tool));
        }
    }

    /** Baris pertamanya, bila itu keterangan yang ditulisnya sendiri; bila tidak, yang dikenali. */
    static String command(String line) {
        Matcher m = NOTE.matcher(line);
        if (m.lookingAt()) return cut(m.group(1));
        if ((m = INSTALL.matcher(line)).find()) return cut(Kata.f("Memasang {0}", m.group(1)));
        if ((m = PULL.matcher(line)).find()) return cut(Kata.f("Mengunduh {0}", m.group(1)));
        if ((m = RUN.matcher(line)).find()) return cut(Kata.f("Menyalakan {0}", m.group(1)));
        return Kata.t("Menjalankan perintah di ruang kerjanya");
    }

    /** Isi yang sebenarnya, atau null. */
    static String detail(JSONObject in) {
        if (in == null) return null;
        for (String k : new String[] {"command", "perintah", "path"}) if (!in.optString(k).isEmpty()) return in.optString(k);
        return in.length() == 0 ? null : in.toString();
    }

    private static String cut(String s) {
        s = s.replaceAll("\\s+", " ").trim();
        return s.length() > LONGEST ? s.substring(0, LONGEST - 1).trim() + "…" : s;
    }

    /** 0:08, 3:41, 1:02:05 */
    static String time(long ms) {
        long s = Math.max(0, ms / 1000);
        return (s >= 3600 ? s / 3600 + ":" + two(s % 3600 / 60) : "" + s / 60) + ":" + two(s % 60);
    }

    private static String two(long n) {
        return n < 10 ? "0" + n : "" + n;
    }

    /** Berapa hal yang tercatat di ingatannya: baris yang berisi, tanpa judul. */
    static int count(String note) {
        int n = 0;
        for (String l : note.split("\n")) if (l.matches(".*[\\p{L}\\p{N}].*") && !l.trim().startsWith("#")) n++;
        return n;
    }
}
