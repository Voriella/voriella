package id.voriella.voriella;

import java.util.Collections;
import java.util.Locale;
import java.util.Map;

/** Bahasa tampilan. */
public final class UjiKata {
    private static int bad;

    private static void ok(String what, boolean yes) {
        System.out.println((yes ? "lulus  " : "GAGAL  ") + what);
        if (!yes) bad++;
    }

    public static void main(String[] a) {
        ok("Indonesia apa adanya", Kata.t("Hapus").equals("Hapus") && Kata.f("{0} langkah {1}", 3, "x").equals("3 langkah x"));
        Map<String, String> en = Map.of("Hapus", "Delete", "{0} dari {1}", "{0} of {1}");
        Kata.use("ja", Locale.JAPAN, Collections.singletonMap("{0} dari {1}", "{1}の{0}"), en);
        ok("terjemahannya, urutan isian boleh berubah", Kata.f("{0} dari {1}", 1, 2).equals("2の1"));
        ok("yang belum ada jatuh ke Inggris, lalu Indonesia", Kata.t("Hapus").equals("Delete") && Kata.t("Tutup").equals("Tutup"));
        ok("isi yang memuat {0} tidak diganti lagi", Kata.f("{0} dari {1}", "{1}", "z").equals("zの{1}"));
        ok("null tetap null", Kata.t(null) == null);
        if (bad > 0) System.exit(1);
    }
}
