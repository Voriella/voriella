package id.voriella.voriella;

import java.util.*;

public final class UjiPanggil {
    static int failed;

    static void ok(String what, boolean good) {
        if (good) return;
        failed++;
        System.out.println("GAGAL " + what);
    }

    static List<Integer> cuts(AsistenPanggil p, short[]... all) {
        List<Integer> l = new ArrayList<>();
        for (short[] a : all) for (int i = 0; i < a.length; i += 1600) {
            short[] b = Arrays.copyOfRange(a, i, Math.min(a.length, i + 1600));
            byte[] o = p.take(b, b.length);
            if (o != null) l.add(o.length / 32);
        }
        return l;
    }

    public static void main(String[] x) {
        for (String s : "Voriella|Hei Voriella.|Hai, Voriela!|Voriella, jam berapa sekarang?|hey foriela|Halo Poriella|vori ella|Hei Vori ela|Hey Voryella|Voriela|Voriellah|Hei Varila.|Hevorila jam berapa|Oriella".split("\\|")) ok("dipanggil: " + s, AsistenPanggil.called(s) != null);
        for (String s : "favorit|varian lama|hai vario|hevea lama|teori lama|di Korea|historia|toko roti|kategori ela|Victoria|Gloria ada|Valeria|sekarang aku mau beli makan Voriella|materi lain|orientasi|memori lama|variasi|polisi|Lorela||pori-pori ada".split("\\|", -1)) ok("bukan panggilan: " + s, AsistenPanggil.called(s) == null);
        ok("sisanya", AsistenPanggil.called("Hei Voriella, jam berapa sekarang?").equals("jam berapa sekarang?") && AsistenPanggil.called("Vori ella nyalakan lampu").equals("nyalakan lampu") && AsistenPanggil.called("Hei Voriella.").isEmpty());
        Random r = new Random(1);
        for (double bg : new double[] {5, 60, 250}) {
            List<Integer> l = cuts(new AsistenPanggil(), UjiDengar.noise(3, bg, r), UjiDengar.noise(1, 3000, r), UjiDengar.noise(2, bg, r), UjiDengar.noise(1.5, 3000, r), UjiDengar.noise(2, bg, r));
            ok("dua ucapan di latar " + bg + ": " + l, l.size() == 2 && l.get(0) > 1500 && l.get(0) < 2200);
        }
        ok("hening", cuts(new AsistenPanggil(), UjiDengar.noise(20, 40, r)).isEmpty());
        ok("ketukan", cuts(new AsistenPanggil(), UjiDengar.noise(2, 30, r), UjiDengar.noise(.06, 8000, r), UjiDengar.noise(3, 30, r)).isEmpty());
        AsistenPanggil p = new AsistenPanggil();
        short[][] talk = new short[60][];
        for (int i = 0; i < talk.length; i++) talk[i] = i % 2 == 0 ? UjiDengar.noise(.4, 3000, r) : UjiDengar.noise(.1, 60, r);
        List<Integer> l = cuts(p, talk);
        ok("bicara panjang hanya diperiksa sekali: " + l, l.size() == 1 && p.cut);
        l = cuts(p, UjiDengar.noise(2, 60, r), UjiDengar.noise(1, 3000, r), UjiDengar.noise(2, 60, r));
        ok("sesudahnya mendengar lagi: " + l, l.size() == 1 && !p.cut);
        System.out.println(failed == 0 ? "Panggil: lulus" : "Panggil: " + failed + " gagal");
        System.exit(failed);
    }
}
