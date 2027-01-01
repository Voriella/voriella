package id.voriella.voriella;

/** Jawaban GitHub yang dipercaya, dan yang harus ditolak. */
public final class UjiRilis {
    private static final String REPO = "https://github.com/Voriella/voriella", SUM = "5c0788819f71cd0cc84a96f6f73acc66b08cde582cc6ca662c27a8c20d42132f";

    private static String answer(String tag, String url, String digest, long size) {
        return "{\"tag_name\":\"" + tag + "\",\"body\":\" Baru \",\"assets\":[{\"name\":\"lain.txt\"},{\"name\":\"voriella.apk\",\"browser_download_url\":\"" + url + "\",\"digest\":\"" + digest + "\",\"size\":" + size + "}]}";
    }

    private static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
        System.out.println("lulus " + what);
    }

    private static boolean refused(String s) {
        try {
            new Rilis(s, REPO);
            return false;
        } catch (org.json.JSONException e) {
            return true;
        }
    }

    public static void main(String[] a) throws Exception {
        String at = REPO + "/releases/download/v0.10.0/voriella.apk", good = "sha256:" + SUM;
        Rilis r = new Rilis(answer("v0.10.0", at, good, 55652011), REPO);
        check(r.version.equals("0.10.0") && r.sum.equals(SUM) && r.notes.equals("Baru") && r.size == 55652011, "rilis terbaca");
        check(r.newer("0.9.9") && r.newer("0.8.9") && !r.newer("0.10.0") && !r.newer("0.10.1") && !r.newer("1.0.0"), "versi dibandingkan sebagai angka");
        check(refused(answer("v0.10.0", "https://contoh.com/voriella.apk", good, 9)), "unduhan dari tempat lain ditolak");
        check(refused(answer("v0.10.0", REPO + "/releases/download/v0.9.0/voriella.apk", good, 9)), "unduhan dari tag lain ditolak");
        check(refused(answer("v0.10.0", at, "", 9)) && refused(answer("v0.10.0", at, "sha256:abc", 9)), "tanpa sidik ditolak");
        check(refused(answer("v0.10.0", at, good, 1L << 40)) && refused(answer("v0.10.0", at, good, 0)), "ukuran aneh ditolak");
        check(refused(answer("terbaru", at, good, 9)) && refused("{}") && refused("<html>"), "jawaban aneh ditolak");
    }
}
