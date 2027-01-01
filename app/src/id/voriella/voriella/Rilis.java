package id.voriella.voriella;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Satu rilis di GitHub, dari jawaban releases/latest. Tanpa Android, supaya bisa diuji. */
final class Rilis {
    private static final Pattern VERSION = Pattern.compile("v?(\\d{1,4})\\.(\\d{1,4})\\.(\\d{1,4})");
    static final String FILE = "voriella.apk";
    private static final long MOST = 300L << 20;

    final String version, url, sum, notes;
    final long size;

    /** repo: alamat halamannya, tanpa garis miring di ujung. Unduhannya harus dari sana, dan harus punya sidik. */
    Rilis(String answer, String repo) throws JSONException {
        JSONObject o = new JSONObject(answer);
        String tag = o.getString("tag_name");
        number(tag);
        version = tag.startsWith("v") ? tag.substring(1) : tag;
        notes = o.optString("body").trim();
        JSONArray a = o.getJSONArray("assets");
        JSONObject apk = null;
        for (int i = 0; i < a.length(); i++) if (FILE.equals(a.getJSONObject(i).optString("name"))) apk = a.getJSONObject(i);
        if (apk == null) throw new JSONException("tidak ada " + FILE);
        url = apk.getString("browser_download_url");
        if (!url.equals(repo + "/releases/download/" + tag + "/" + FILE)) throw new JSONException("alamat unduhan");
        String digest = apk.optString("digest");
        if (!digest.matches("sha256:[0-9a-f]{64}")) throw new JSONException("tanpa sidik");
        sum = digest.substring(7);
        size = apk.getLong("size");
        if (size <= 0 || size > MOST) throw new JSONException("ukuran");
    }

    private static long number(String version) throws JSONException {
        Matcher m = VERSION.matcher(version);
        if (!m.matches()) throw new JSONException("versi " + version);
        return Long.parseLong(m.group(1)) * 100000000 + Long.parseLong(m.group(2)) * 10000 + Long.parseLong(m.group(3));
    }

    boolean newer(String than) throws JSONException {
        return number(version) > number(than);
    }
}
