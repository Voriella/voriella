package id.voriella.voriella;

import java.time.LocalDateTime;

/** Kata waktu dari pengguna. Sekarang: Jumat, 1 Januari 2027, 15.30. */
final class UjiWaktu {
    public static void main(String[] a) {
        LocalDateTime now = LocalDateTime.of(2027, 1, 1, 15, 30);
        String[][] when = {{"jam 5 pagi", "02T05:00"}, {"setengah tujuh malam", "01T18:30"}, {"jam 4 lewat seperempat subuh", "02T04:15"}, {"besok jam 9 pagi", "02T09:00"}, {"senin depan jam 2 siang", "04T14:00"},
                {"nanti malam jam 8", "01T20:00"}, {"lusa jam 7 pagi", "03T07:00"}, {"besok pagi jam setengah 6", "02T05:30"}, {"jam 9 malam", "01T21:00"}, {"pukul 13.45", "02T13:45"}, {"besok sore jam 4", "02T16:00"},
                {"tanggal 10 jam 8 pagi", "10T08:00"}, {"nanti jam 5 sore", "01T17:00"}, {"rabu jam 7 malam", "06T19:00"}, {"jam 4", "01T16:00"}, {"jam 7", "01T19:00"}, {"3 januari jam 10", "03T10:00"}, {"25 menit lagi", "01T15:55"},
                {"jam 12 malam", "02T00:00"}, {"jam 12 siang", "02T12:00"}, {"jumat jam 8 pagi", "08T08:00"}, {"jam 5 kurang 10 sore", "01T16:50"}, {"jam 2 malam", "02T02:00"}, {"jam dua belas siang", "02T12:00"},
                {"tomorrow at 7 am", "02T07:00"}, {"at 6:30 pm", "01T18:30"}, {"in 2 hours", "01T17:30"}, {"monday 9 am", "04T09:00"}, {"jam 15.45", "01T15:45"}, {"minggu jam 9 pagi", "03T09:00"}, {"senin minggu depan jam 9 pagi", "04T09:00"}};
        for (String[] w : when) same(w[0], "" + WaktuKata.when(w[0], now), "2027-01-" + w[1]);
        for (String w : new String[] {"sekarang", "besok", "nanti", "", "jam 99", "tanggal 40 jam 8"}) same(w, "" + WaktuKata.when(w, now), "null");
        same("tanggal 31 dari Februari", "" + WaktuKata.when("tanggal 31 jam 8 pagi", LocalDateTime.of(2027, 2, 1, 9, 0)), "2027-03-31T08:00");
        same("29 februari", "" + WaktuKata.when("29 februari 2027 jam 8 pagi", now), "null");
        String days = WaktuKata.days(java.time.LocalDate.of(2026, 12, 31));
        same("awal hari di sekitarnya", days.substring(0, days.indexOf(", 3 hari")), "Kemarin Rabu 30 Desember 2026, Hari ini Kamis 31 Desember 2026, Besok Jumat 1 Januari 2027, Lusa Sabtu 2 Januari 2027");
        same("akhirnya seminggu lagi", days.substring(days.lastIndexOf(", ") + 2), "7 hari lagi Kamis 7 Januari 2027");
        Object[][] span = {{"10 menit", 600}, {"satu setengah jam", 5400}, {"1 jam setengah", 5400}, {"2 jam setengah", 9000}, {"setengah jam", 1800}, {"90 detik", 90}, {"dua puluh lima menit", 1500}, {"1 jam 15 menit", 4500},
                {"sejam", 3600}, {"semenit", 60}, {"an hour", 3600}, {"5 minutes", 300}, {"lima belas menit", 900}, {"sebentar", 0}};
        for (Object[] s : span) same((String) s[0], "" + WaktuKata.span((String) s[0]), "" + s[1]);
        Object[][] sums = {{"3750*48", 180000.}, {"287500/6", 287500 / 6.}, {"420000*(1-35/100)", 273000.}, {"6.250.000 - 1.875.000", 4375000.}, {"2^3^2", 512.}, {"12 x 3", 36.}, {"-5+2", -3.}, {"50%*200", 100.}, {"2.5*4", 10.}};
        for (Object[] s : sums) same((String) s[0], "" + WaktuKata.count((String) s[0]), "" + s[1]);
        for (String s : new String[] {"1/0", "", "2+", "(1", "halo"}) try {
            throw new AssertionError(s + " = " + WaktuKata.count(s));
        } catch (IllegalArgumentException good) {
        }
        System.out.println("lulus waktu dan hitungan dari kata");
    }

    private static void same(String what, String got, String want) {
        if (!got.equals(want)) throw new AssertionError("“" + what + "” = " + got + ", seharusnya " + want);
    }
}
