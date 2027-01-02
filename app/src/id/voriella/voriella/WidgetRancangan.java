package id.voriella.voriella;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Rancangan widget buatan Voriella: bentuk, tulisan, dan gambar di atas kanvas, dengan nilai berupa rumus. Di sini rumusnya dihitung menjadi
 * bentuk yang siap digambar (WidgetLukis), dan ketukannya diterapkan ke datanya. Hanya data; tidak ada skrip. Tanpa Android, supaya bisa diuji.
 */
final class WidgetRancangan {
    static final List<String> SIZES = Arrays.asList("2x2", "4x1", "4x2", "4x4");
    private static final int MOST = 1500, ROWS = 60, DEEPEST = 8;

    private static final String ALL = "id jenis x y buram putar skala poros tampil bayang kabur ketuk nama";
    private static final Map<String, String> FIELDS = new HashMap<>();
    private static final Map<String, String> MUST = new HashMap<>();

    static {
        FIELDS.put("kotak", "w h sudut isi garis tebal");
        FIELDS.put("lingkaran", "r isi garis tebal");
        FIELDS.put("busur", "r dari sapu garis tebal datar");
        FIELDS.put("jalur", "d isi garis tebal");
        FIELDS.put("teks", "teks ukuran tebal lebar baris rata isi huruf jarak");
        FIELDS.put("ikon", "ikon ukuran isi");
        FIELDS.put("gambar", "w h sudut sumber");
        FIELDS.put("grup", "anak ulang maks dx dy kolom");
        MUST.put("kotak", "w h");
        MUST.put("lingkaran", "r");
        MUST.put("busur", "r sapu garis tebal");
        MUST.put("jalur", "d");
        MUST.put("teks", "teks ukuran");
        MUST.put("ikon", "ikon ukuran");
        MUST.put("gambar", "w h sumber");
        MUST.put("grup", "anak");
    }

    private static final Set<String> NUMBERS = new HashSet<>(Arrays.asList("x y buram putar skala kabur w h sudut tebal r dari sapu ukuran lebar baris jarak maks dx dy kolom".split(" ")));
    private static final Set<String> COLORS = new HashSet<>(Arrays.asList("isi", "garis"));
    private static final Set<String> TEXTS = new HashSet<>(Arrays.asList("d", "teks", "ikon", "nama"));
    private static final List<String> DOES = Arrays.asList("ubah", "tambah", "hapus", "jalankan", "masukan", "ke", "lokasi", "segarkan", "layar", "tanya");

    static final Set<String> ICONS = new HashSet<>(Arrays.asList(("account_circle add arrow_back arrow_forward attach_file calendar_today call camera check close delete download edit error event fast_forward "
            + "fast_rewind favorite favorite_border folder help home info keyboard_control location_on lock lock_open mail menu more_horiz more_vert notifications notifications_off pause payment person "
            + "phone photo play_arrow print refresh search send settings share shopping_cart skip_next skip_previous star star_border star_half stop upload visibility visibility_off volume_down volume_mute "
            + "volume_off volume_up warning").split(" ")));

    private static final class Salah extends IllegalArgumentException {
        Salah(String where, String what) {
            super(where + ": " + what);
        }
    }

    private WidgetRancangan() { }

    // ---- Keadaan yang bisa dibaca rumus ----

    static JSONObject time(long now) throws JSONException {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(now);
        java.util.Date d = new java.util.Date(now);
        return new JSONObject().put("ms", now).put("jam", c.get(Calendar.HOUR_OF_DAY)).put("menit", c.get(Calendar.MINUTE)).put("tanggal", c.get(Calendar.DATE))
                .put("bulan", c.get(Calendar.MONTH) + 1).put("tahun", c.get(Calendar.YEAR)).put("hari", c.get(Calendar.DAY_OF_WEEK) - 1)
                .put("pukul", new java.text.SimpleDateFormat("HH.mm", Rumus.ID).format(d)).put("nama_hari", new java.text.SimpleDateFormat("EEEE", Kata.locale()).format(d))
                .put("nama_bulan", new java.text.SimpleDateFormat("MMMM", Kata.locale()).format(d));
    }

    /** live: {langsung, gagal, diperbarui}. */
    static Rumus.Isi env(JSONObject design, JSONObject live, JSONObject phone, long now) throws JSONException {
        Rumus.Isi i = new Rumus.Isi(design.getJSONObject("data"));
        i.now = now;
        i.local.put("t", 0.0);
        i.local.put("waktu", time(now));
        i.local.put("hp", phone);
        for (String k : new String[] {"langsung", "gagal", "diperbarui"}) i.local.put(k, live != null && live.optJSONObject(k) != null ? live.getJSONObject(k) : new JSONObject());
        return i;
    }

    // ---- Nilai isian ----

    private static final Pattern HOLE = Pattern.compile("\\{([^{}]+)\\}");

    /** "=rumus", atau tulisan dengan {rumus} di dalamnya. */
    static Object value(Object v, Rumus.Isi i) {
        if (!(v instanceof String)) return Rumus.plain(v);
        String s = (String) v;
        if (s.startsWith("=")) return Rumus.read(s.substring(1)).of(i);
        Matcher m = HOLE.matcher(s);
        if (!m.find()) return s;
        StringBuilder b = new StringBuilder();
        int at = 0;
        do {
            b.append(s, at, m.start()).append(Rumus.text(Rumus.read(m.group(1)).of(i)));
            at = m.end();
        } while (m.find());
        return b.append(s.substring(at)).toString();
    }

    private static boolean moves(Object v) {
        if (v instanceof String) {
            String s = (String) v;
            if (s.startsWith("=")) return Rumus.read(s.substring(1)).moves;
            for (Matcher m = HOLE.matcher(s); m.find(); ) if (Rumus.read(m.group(1)).moves) return true;
            return false;
        }
        if (v instanceof JSONArray) for (int k = 0; k < ((JSONArray) v).length(); k++) if (moves(((JSONArray) v).opt(k))) return true;
        if (v instanceof JSONObject) for (Iterator<String> k = ((JSONObject) v).keys(); k.hasNext(); ) {
            String n = k.next();
            if (!n.equals("ketuk") && !n.equals("jenis") && !n.equals("id") && moves(((JSONObject) v).opt(n))) return true;
        }
        return false;
    }

    /** Bagian yang bergerak: {pertama, sesudah yang terakhir} di daftar gambar; {n, n} bila semuanya diam. */
    static int[] moving(JSONObject design) throws JSONException {
        JSONArray g = design.getJSONArray("gambar");
        int a = g.length(), b = g.length();
        for (int k = 0; k < g.length(); k++) if (moves(g.get(k))) {
            if (a == g.length()) a = k;
            b = k + 1;
        }
        return new int[] {a, b};
    }

    private static double number(JSONObject o, String k, double none, Rumus.Isi i, String at) {
        if (!o.has(k)) return none;
        Object v = o.opt(k);
        if (v instanceof String && !((String) v).startsWith("=")) throw new Salah(at, k + " harus angka, atau rumus yang diawali “=”.");
        double d = Rumus.number(value(v, i));
        if (Double.isNaN(d) || Double.isInfinite(d) || Math.abs(d) > 100_000) throw new Salah(at, k + " di luar batas.");
        return Math.round(d * 1000) / 1000.0;
    }

    private static Object color(Object v, Rumus.Isi i, String at) throws JSONException {
        if (v instanceof JSONObject) {
            JSONObject o = (JSONObject) v, r = new JSONObject();
            String kind = o.has("gradasi") ? "gradasi" : "pancar";
            JSONArray all = o.optJSONArray(kind), c = new JSONArray();
            if (all == null || all.length() < 2 || all.length() > 8) throw new Salah(at, "gradasi harus {\"gradasi\": [2 sampai 8 warna], \"arah\": derajat} atau {\"pancar\": [warna dari tengah ke tepi]}.");
            for (int k = 0; k < all.length(); k++) c.put(color(all.get(k), i, at));
            return r.put(kind, c).put("arah", number(o, "arah", 180, i, at));
        }
        Object s = value(v, i);
        if (!(s instanceof String)) throw new Salah(at, "warna harus #RRGGBB atau #RRGGBBAA.");
        try {
            Rumus.color((String) s);
        } catch (IllegalArgumentException e) {
            throw new Salah(at, e.getMessage());
        }
        return s;
    }

    // ---- Menghitung satu bingkai ----

    /** Satu tempat yang bisa diketuk, dalam satuan kanvas. */
    static final class Titik {
        float left, top, right, bottom;
        /** Letak elemennya di rancangan, misalnya "2/0", dan baris ulangannya, misalnya "3". */
        String path, rows;
        String label;
        /** Isi barisnya saat digambar: ketukan pada baris yang sudah bergeser tidak boleh kena baris lain. */
        int mark;
        JSONObject does;
    }

    private static final class Kerja {
        final Rumus.Isi i;
        final List<Titik> taps;
        int left = MOST;

        Kerja(Rumus.Isi i, List<Titik> taps) {
            this.i = i;
            this.taps = taps;
        }
    }

    /** Elemen ke-from sampai sebelum to. t: 0 sampai 1. taps boleh null. */
    static JSONArray frame(JSONObject design, Rumus.Isi i, int from, int to, double t, List<Titik> taps) throws JSONException {
        i.local.put("t", t);
        i.steps = 400_000;
        JSONArray out = new JSONArray(), g = design.getJSONArray("gambar");
        Kerja k = new Kerja(i, taps);
        for (int n = from; n < to; n++) shape(g.get(n), k, out, "gambar[" + n + "]", "" + n, "", 0, 1, 0, 0, 0);
        return out;
    }

    private static float[] shape(Object any, Kerja k, JSONArray out, String at, String path, String rows, int mark, double s, double tx, double ty, int deep) throws JSONException {
        if (!(any instanceof JSONObject)) throw new Salah(at, "harus objek.");
        if (deep > DEEPEST) throw new Salah(at, "grupnya terlalu bertumpuk.");
        if (--k.left < 0) throw new Salah(at, "terlalu banyak yang digambar, paling banyak " + MOST + ".");
        JSONObject o = (JSONObject) any;
        Rumus.Isi i = k.i;
        String kind = o.optString("jenis");
        if (!FIELDS.containsKey(kind)) throw new Salah(at, "jenis “" + kind + "” tidak ada. Yang ada: " + String.join(", ", new java.util.TreeSet<>(FIELDS.keySet())) + ".");
        try {
            if (o.has("tampil") && !Rumus.yes(value(o.get("tampil"), i))) return null;
            JSONObject r = new JSONObject().put("jenis", kind);
            for (Iterator<String> it = o.keys(); it.hasNext(); ) {
                String n = it.next();
                Object v = o.get(n);
                if (NUMBERS.contains(n)) r.put(n, number(o, n, 0, i, at));
                else if (COLORS.contains(n)) r.put(n, color(v, i, at));
                else if (TEXTS.contains(n)) {
                    String x = Rumus.text(value(v, i));
                    if (n.equals("ikon") && !ICONS.contains(x)) throw new Salah(at, "ikon “" + x + "” tidak ada. Yang ada: " + String.join(", ", new java.util.TreeSet<>(ICONS)) + ". Selain itu, gambar sendiri dengan jalur.");
                    if (x.length() > 8000) throw new Salah(at, n + " terlalu panjang.");
                    r.put(n, x);
                } else if (n.equals("sumber")) {
                    Object x = value(v, i);
                    r.put(n, x instanceof String ? x : "");
                } else if (n.equals("datar")) r.put(n, Rumus.yes(value(v, i)));
                else if (n.equals("rata") || n.equals("huruf")) r.put(n, v);
                else if (n.equals("poros")) {
                    JSONObject p = new JSONObject().put("a", ((JSONArray) v).get(0)).put("b", ((JSONArray) v).get(1));
                    r.put(n, new JSONArray().put(number(p, "a", 0, i, at)).put(number(p, "b", 0, i, at)));
                } else if (n.equals("bayang")) {
                    JSONObject b = (JSONObject) v;
                    r.put(n, new JSONObject().put("warna", color(b.opt("warna"), i, at)).put("kabur", number(b, "kabur", 8, i, at)).put("x", number(b, "x", 0, i, at)).put("y", number(b, "y", 0, i, at)));
                }
            }
            double z = r.optDouble("skala", 1), w = r.optDouble("w"), h = r.optDouble("h"), rad = r.optDouble("r");
            boolean box = kind.equals("kotak") || kind.equals("gambar");
            JSONArray p = r.optJSONArray("poros");
            double px = p != null ? p.getDouble(0) : box ? w / 2 : 0, py = p != null ? p.getDouble(1) : box ? h / 2 : 0;
            double nx = tx + s * (r.optDouble("x", 0) + px * (1 - z)), ny = ty + s * (r.optDouble("y", 0) + py * (1 - z)), ns = s * z;
            float[] b = null;  // kotak yang memuatnya, di koordinat elemen ini
            if (box) b = new float[] {0, 0, (float) w, (float) h};
            else if (kind.equals("lingkaran") || kind.equals("busur")) b = new float[] {(float) -rad, (float) -rad, (float) rad, (float) rad};
            else if (kind.equals("ikon")) b = new float[] {0, 0, (float) r.getDouble("ukuran"), (float) r.getDouble("ukuran")};
            else if (kind.equals("teks")) {
                double u = r.getDouble("ukuran"), wide = r.has("lebar") ? r.getDouble("lebar") : u * .55 * r.getString("teks").length();
                String side = r.has("lebar") ? "kiri" : r.optString("rata");
                double l = side.equals("tengah") ? -wide / 2 : side.equals("kanan") ? -wide : 0;
                b = new float[] {(float) l, 0, (float) (l + wide), (float) (u * 1.25 * Math.max(1, r.optDouble("baris", 1)))};
            } else if (kind.equals("jalur")) {
                Jalur j = new Jalur(r.getString("d"));
                b = new float[] {j.left, j.top, j.right, j.bottom};
            }
            if (b != null) b = new float[] {(float) (nx + ns * b[0]), (float) (ny + ns * b[1]), (float) (nx + ns * b[2]), (float) (ny + ns * b[3])};
            else {
                JSONArray in = new JSONArray(), kids = o.getJSONArray("anak");
                boolean loops = o.has("ulang");
                Object over = loops ? value(o.get("ulang"), i) : null;
                if (loops && over != null && !(over instanceof JSONArray) && !(over instanceof Double)) throw new Salah(at, "ulang harus daftar atau angka.");
                int most = (int) Math.min(ROWS, r.optDouble("maks", ROWS)), cols = (int) Math.max(1, r.optDouble("kolom", 1));
                int n = !loops ? 1 : over == null ? 0 : Math.min(most, over instanceof JSONArray ? ((JSONArray) over).length() : (int) Rumus.number(over));
                Object hadRow = i.local.get("baris"), hadI = i.local.get("i");
                boolean had = i.local.containsKey("i");
                for (int q = 0; q < n; q++) {
                    Object row = over instanceof JSONArray ? ((JSONArray) over).opt(q) : null;
                    double ox = loops ? (cols > 1 ? q % cols : r.has("dy") ? 0 : q) * r.optDouble("dx", 0) : 0, oy = loops ? (cols > 1 ? q / cols : q) * r.optDouble("dy", 0) : 0;
                    JSONArray to = in;
                    if (loops) {
                        i.local.put("i", (double) q);
                        i.local.put("baris", row);
                        to = new JSONArray();
                    }
                    for (int c = 0; c < kids.length(); c++) {
                        float[] kid = shape(kids.get(c), k, to, at + ".anak[" + c + "]", path + "/" + c, loops ? rows + q + "," : rows, loops ? mark * 31 + String.valueOf(row).hashCode() : mark, ns, nx + ns * ox, ny + ns * oy, deep + 1);
                        if (kid != null) b = b == null ? kid : new float[] {Math.min(b[0], kid[0]), Math.min(b[1], kid[1]), Math.max(b[2], kid[2]), Math.max(b[3], kid[3])};
                    }
                    if (loops) in.put(new JSONObject().put("jenis", "grup").put("x", ox).put("y", oy).put("anak", to));
                }
                if (loops && had) {
                    i.local.put("i", hadI);
                    i.local.put("baris", hadRow);
                } else if (loops) {
                    i.local.remove("i");
                    i.local.remove("baris");
                }
                r.put("anak", in);
            }
            if (k.taps != null && o.has("ketuk") && b != null) {
                Titik d = new Titik();
                d.left = b[0];
                d.top = b[1];
                d.right = b[2];
                d.bottom = b[3];
                d.path = path;
                d.rows = rows;
                d.mark = mark;
                d.label = r.optString("nama");
                d.does = o.getJSONObject("ketuk");
                k.taps.add(d);
            }
            out.put(r);
            return b;
        } catch (Salah e) {
            throw e;
        } catch (IllegalArgumentException e) {
            throw new Salah(at, e.getMessage());
        } catch (ClassCastException | JSONException e) {
            throw new Salah(at, "isiannya berbentuk salah. " + e.getMessage());
        }
    }

    // ---- Memeriksa rancangan ----

    /** Kesalahan yang bisa diperbaiki Voriella; kosong bila rancangannya bisa dipakai. live: hasil programnya, atau null. */
    static List<String> check(JSONObject design, JSONObject live, JSONObject phone) {
        List<String> bad = new ArrayList<>();
        try {
            if (!SIZES.contains(design.optString("ukuran"))) bad.add("ukuran harus salah satu dari " + String.join(", ", SIZES) + ".");
            JSONArray k = design.optJSONArray("kanvas");
            if (k == null || k.length() != 2 || !(k.optDouble(0) >= 40 && k.optDouble(0) <= 1000 && k.optDouble(1) >= 40 && k.optDouble(1) <= 1000)) bad.add("kanvas harus [lebar, tinggi], masing-masing 40 sampai 1000.");
            double loop = design.optDouble("putaran", 3), rate = design.optDouble("bingkai", 12);
            if (!(loop >= .5 && loop <= 10)) bad.add("putaran harus 0.5 sampai 10 detik.");
            if (!(rate >= 2 && rate <= 20)) bad.add("bingkai harus 2 sampai 20 tiap detik.");
            for (Iterator<String> i = design.getJSONObject("data").keys(); i.hasNext(); ) {
                String n = i.next();
                if (!n.matches("[A-Za-z_][A-Za-z0-9_]*") || Rumus.OWN.contains(n)) bad.add("data: nama “" + n + "” tidak boleh dipakai.");
            }
            refresh(design, bad);
            JSONArray g = design.getJSONArray("gambar");
            if (g.length() == 0) bad.add("gambar masih kosong.");
            for (int n = 0; n < g.length(); n++) form(g.get(n), "gambar[" + n + "]", bad, 0);
            if (!bad.isEmpty()) return bad;
            JSONObject copy = new JSONObject(design.toString());
            Rumus.Isi i = env(copy, live, phone, System.currentTimeMillis());
            for (double t : new double[] {.5, .25, 0}) {
                List<Titik> taps = new ArrayList<>();
                frame(copy, i, 0, g.length(), t, taps);
                if (t == 0) for (Titik d : taps) try {
                    JSONObject c = new JSONObject(design.toString());
                    if (c.toString().length() < 60_000) tap(c, env(c, live, phone, i.now), d.path, d.rows, d.mark);
                } catch (IllegalArgumentException e) {
                    bad.add("ketuk di gambar[" + d.path.replace("/", "].anak[") + "]: " + e.getMessage());
                    break;
                }
            }
        } catch (JSONException | IllegalArgumentException e) {
            bad.add(e.getMessage());
        }
        return bad.size() > 12 ? bad.subList(0, 12) : bad;
    }

    private static void refresh(JSONObject design, List<String> bad) throws JSONException {
        JSONArray s = design.getJSONArray("segar");
        if (s.length() > 4) bad.add("segar paling banyak 4.");
        for (int n = 0; n < s.length(); n++) {
            JSONObject o = s.optJSONObject(n);
            String at = "segar[" + n + "]";
            if (o == null) {
                bad.add(at + " harus objek.");
                continue;
            }
            for (Iterator<String> i = o.keys(); i.hasNext(); ) {
                String f = i.next();
                if (!Arrays.asList("setiap", "jalankan", "masukan", "ke").contains(f)) bad.add(at + ": isian " + f + " tidak dikenal.");
            }
            if (!(o.optDouble("setiap") >= 60)) bad.add(at + ": setiap sedikitnya 60 detik.");
            program(o, at, bad);
        }
    }

    private static void program(JSONObject o, String at, List<String> bad) {
        if (!o.optString("jalankan").matches("[A-Za-z0-9][A-Za-z0-9_.-]{0,63}")) bad.add(at + ": jalankan harus nama berkas di /voriella/alat, tanpa folder.");
        if (!o.optString("ke").matches("[A-Za-z_][A-Za-z0-9_]{0,39}")) bad.add(at + ": ke harus nama tempat hasilnya, dibaca sebagai langsung.<nama>.");
    }

    /** Nama isian dan rumus di semua cabang, juga yang sedang tidak tampil. */
    private static void form(Object any, String at, List<String> bad, int deep) {
        if (bad.size() >= 12) return;
        JSONObject o = any instanceof JSONObject ? (JSONObject) any : null;
        String kind = o == null ? "" : o.optString("jenis"), own = FIELDS.get(kind);
        if (own == null || deep > DEEPEST) {
            bad.add(at + ": jenis “" + kind + "” tidak ada. Yang ada: " + String.join(", ", new java.util.TreeSet<>(FIELDS.keySet())) + ".");
            return;
        }
        for (Iterator<String> i = o.keys(); i.hasNext(); ) {
            String n = i.next();
            Object v = o.opt(n);
            if (!(" " + ALL + " " + own + " ").contains(" " + n + " ")) bad.add(at + " (" + kind + "): isian " + n + " tidak dikenal. Yang ada: " + own + " " + ALL.substring(9) + ".");
            else if (n.equals("poros") && !(v instanceof JSONArray && ((JSONArray) v).length() == 2)) bad.add(at + ": poros harus [x, y].");
            else if (n.equals("bayang") && !(v instanceof JSONObject && ((JSONObject) v).has("warna"))) bad.add(at + ": bayang harus {warna, kabur, x, y}.");
            else if (n.equals("rata") && !Arrays.asList("kiri", "tengah", "kanan").contains(v)) bad.add(at + ": rata harus kiri, tengah, atau kanan.");
            else if (n.equals("huruf") && !Arrays.asList("biasa", "serif", "mono", "tulis").contains(v)) bad.add(at + ": huruf harus biasa, serif, mono, atau tulis.");
            else if (n.equals("anak")) {
                JSONArray a = v instanceof JSONArray ? (JSONArray) v : null;
                if (a == null || a.length() == 0) bad.add(at + ": anak harus daftar yang berisi.");
                else for (int k = 0; k < a.length(); k++) form(a.opt(k), at + ".anak[" + k + "]", bad, deep + 1);
            } else if (n.equals("ketuk")) does(v, at + ".ketuk", bad);
            else formulas(v, at + "." + n, bad);
        }
        for (String n : MUST.get(kind).split(" ")) if (!o.has(n)) bad.add(at + " (" + kind + "): isian " + n + " belum ada.");
        if (o.has("ketuk") && !kind.equals("teks") && !o.has("nama")) bad.add(at + ": yang bisa diketuk harus punya nama, untuk pembaca layar.");
    }

    private static void formulas(Object v, String at, List<String> bad) {
        try {
            moves(v);
        } catch (IllegalArgumentException e) {
            bad.add(at + ": " + e.getMessage());
        }
    }

    /** Program yang diberi lokasi HP saat tombolnya diketuk. */
    static java.util.Set<String> placed(Object v) {
        java.util.Set<String> all = new java.util.TreeSet<>();
        if (v instanceof JSONArray) for (int k = 0; k < ((JSONArray) v).length(); k++) all.addAll(placed(((JSONArray) v).opt(k)));
        if (v instanceof JSONObject) {
            JSONObject o = (JSONObject) v, does = o.optJSONObject("ketuk");
            if (does != null && does.optBoolean("lokasi")) all.add(does.optString("jalankan"));
            for (Iterator<String> i = o.keys(); i.hasNext(); ) all.addAll(placed(o.opt(i.next())));
        }
        return all;
    }

    private static void does(Object v, String at, List<String> bad) {
        JSONObject o = v instanceof JSONObject ? (JSONObject) v : null;
        if (o == null || o.length() == 0) {
            bad.add(at + " harus objek, misalnya {\"ubah\": {\"hitungan\": \"=hitungan + 1\"}}.");
            return;
        }
        for (Iterator<String> i = o.keys(); i.hasNext(); ) {
            String n = i.next();
            if (!DOES.contains(n)) bad.add(at + ": “" + n + "” tidak dikenal. Yang ada: " + String.join(", ", DOES) + ".");
        }
        if ((o.has("layar") || o.has("tanya")) && o.length() > 1) bad.add(at + ": layar dan tanya harus sendirian.");
        if (o.has("ubah") && !(o.opt("ubah") instanceof JSONObject)) bad.add(at + ": ubah harus objek {tempat: nilai}.");
        if (o.has("tambah") && (o.optJSONObject("tambah") == null || !o.optJSONObject("tambah").has("daftar") || !o.optJSONObject("tambah").has("nilai"))) bad.add(at + ": tambah harus {\"daftar\": \"nama\", \"nilai\": …}.");
        if (o.has("jalankan")) program(o, at, bad);
        if (o.has("lokasi") && (!Boolean.TRUE.equals(o.opt("lokasi")) || !o.has("jalankan") || o.has("masukan") && !(o.opt("masukan") instanceof JSONObject)))
            bad.add(at + ": lokasi harus true, bersama jalankan dan ke. Bila ada masukan, masukannya harus objek.");
        formulas(v, at, bad);
    }

    // ---- Ketukan ----

    private static Object deep(Object v, Rumus.Isi i) throws JSONException {
        if (v instanceof JSONObject) {
            JSONObject r = new JSONObject();
            for (Iterator<String> k = ((JSONObject) v).keys(); k.hasNext(); ) {
                String n = k.next();
                r.put(n, deep(((JSONObject) v).get(n), i));
            }
            return r;
        }
        if (v instanceof JSONArray) {
            JSONArray r = new JSONArray();
            for (int k = 0; k < ((JSONArray) v).length(); k++) r.put(deep(((JSONArray) v).get(k), i));
            return r;
        }
        Object x = value(v, i);
        if (x instanceof JSONObject) return new JSONObject(x.toString());
        if (x instanceof JSONArray) return new JSONArray(x.toString());
        if (x instanceof Double) {
            double d = (Double) x;
            if (Double.isNaN(d) || Double.isInfinite(d)) return 0;
            if (d == Math.rint(d) && Math.abs(d) < 1e15) return (long) d;
        }
        return x == null ? JSONObject.NULL : x;
    }

    /** Menuju elemen yang diketuk, sambil mengisi baris dan i seperti saat digambar. Null bila barisnya sudah berubah. */
    private static JSONObject find(JSONObject design, Rumus.Isi i, String path, String rows, int mark) throws JSONException {
        String[] p = path.split("/"), r = rows.isEmpty() ? new String[0] : rows.split(",");
        int used = 0, seen = 0;
        JSONArray l = design.getJSONArray("gambar");
        JSONObject o = null;
        for (int k = 0; k < p.length; k++) {
            o = l.optJSONObject(Integer.parseInt(p[k]));
            if (o == null) return null;
            if (k == p.length - 1) break;
            if (o.has("ulang")) {
                if (used >= r.length) return null;
                Object over = value(o.get("ulang"), i);
                int q = Integer.parseInt(r[used++]);
                Object row = over instanceof JSONArray ? ((JSONArray) over).opt(q) : null;
                if (over instanceof JSONArray && q >= ((JSONArray) over).length()) return null;
                i.local.put("i", (double) q);
                i.local.put("baris", row);
                seen = seen * 31 + String.valueOf(row).hashCode();
            }
            l = o.optJSONArray("anak");
            if (l == null) return null;
        }
        return seen == mark ? o : null;
    }

    private static final Pattern LAST = Pattern.compile("^(.+?)(?:\\.([A-Za-z0-9_]+)|\\[([^\\[\\]]+)\\])$");

    private static Object inside(String where, Rumus.Isi i) {
        String root = where.split("[.\\[]", 2)[0].trim();
        if (!root.equals("baris") && (Rumus.OWN.contains(root) || !i.data.has(root))) throw new IllegalArgumentException("“" + where + "” bukan tempat di data widget ini.");
        return Rumus.read(where).of(i);
    }

    private static void put(String where, Object v, Rumus.Isi i) throws JSONException {
        Matcher m = LAST.matcher(where.trim());
        if (!m.matches()) {
            inside(where, i);
            i.data.put(where.trim(), v);
            return;
        }
        Object of = inside(m.group(1), i), key = m.group(2) != null ? m.group(2) : Rumus.read(m.group(3)).of(i);
        if (of instanceof JSONObject) ((JSONObject) of).put(Rumus.text(key), v);
        else if (of instanceof JSONArray && Rumus.number(key) >= 0 && Rumus.number(key) < ((JSONArray) of).length()) ((JSONArray) of).put((int) Rumus.number(key), v);
        else throw new IllegalArgumentException("“" + where + "” tidak ada di datanya.");
    }

    /**
     * Mengubah data rancangan ini menurut ketukan. Hasilnya program yang harus dijalankan {jalankan, masukan, ke}, objek kosong bila tidak ada,
     * atau null bila ketukannya sudah tidak berlaku.
     */
    static JSONObject tap(JSONObject design, Rumus.Isi i, String path, String rows, int mark) throws JSONException {
        JSONObject o = find(design, i, path, rows, mark), does = o == null ? null : o.optJSONObject("ketuk"), run = new JSONObject();
        if (does == null) return null;
        JSONObject set = does.optJSONObject("ubah"), more = does.optJSONObject("tambah");
        Map<String, Object> next = new java.util.LinkedHashMap<>();  // semuanya dihitung dari keadaan sebelum diketuk
        if (set != null) for (Iterator<String> k = set.keys(); k.hasNext(); ) {
            String n = k.next();
            next.put(n, deep(set.get(n), i));
        }
        Object add = more == null ? null : deep(more.get("nilai"), i);
        if (does.has("jalankan")) run.put("jalankan", does.getString("jalankan")).put("masukan", does.has("masukan") ? deep(does.get("masukan"), i) : JSONObject.NULL).put("ke", does.getString("ke"));
        if (does.optBoolean("lokasi")) run.put("lokasi", true);
        for (Map.Entry<String, Object> e : next.entrySet()) put(e.getKey(), e.getValue(), i);
        if (more != null) {
            Object l = inside(more.getString("daftar"), i);
            if (!(l instanceof JSONArray)) throw new IllegalArgumentException("“" + more.getString("daftar") + "” bukan daftar.");
            if (((JSONArray) l).length() >= 500) throw new IllegalArgumentException("Daftarnya penuh.");
            ((JSONArray) l).put(add);
        }
        if (does.has("hapus")) {
            Matcher m = LAST.matcher(does.getString("hapus").trim());
            if (!m.matches() || m.group(3) == null) throw new IllegalArgumentException("hapus harus menunjuk satu baris, misalnya \"barang[i]\".");
            Object l = inside(m.group(1), i);
            if (!(l instanceof JSONArray)) throw new IllegalArgumentException("“" + m.group(1) + "” bukan daftar.");
            ((JSONArray) l).remove((int) Rumus.number(Rumus.read(m.group(3)).of(i)));
        }
        if (does.optBoolean("segarkan")) run.put("segarkan", true);
        return run;
    }
}
