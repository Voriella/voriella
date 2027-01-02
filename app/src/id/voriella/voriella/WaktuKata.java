package id.voriella.voriella;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.YearMonth;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** "besok jam setengah 7 malam" menjadi waktu. Model kecil sering salah menghitung tanggal, jadi ia hanya menyalin kata pengguna. */
final class WaktuKata {
    private static final String[] NUMBERS = {"nol", "satu", "dua", "tiga", "empat", "lima", "enam", "tujuh", "delapan", "sembilan", "sepuluh", "sebelas"},
            ENGLISH = {"zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve"},
            MONTHS = {"jan", "feb", "mar", "apr", "mei|may", "jun", "jul", "agu|aug", "sep", "okt|oct", "nov", "des|dec"},
            DAYS = {"senin|monday", "selasa|tuesday", "rabu|wednesday", "kamis|thursday", "jumat|jum'at|friday", "sabtu|saturday", "minggu|sunday|ahad"};
    private static final String PART = "(pagi|siang|sore|petang|malam|subuh|dini hari|am|pm|a\\.m\\.|p\\.m\\.|in the morning|in the afternoon|in the evening|at night)";

    private WaktuKata() { }

    /** Hari di sekitar hari ini, sudah jadi: model kecil sering salah bila menghitungnya sendiri. */
    static String days(LocalDate today) {
        String[] name = {"Kemarin", "Hari ini", "Besok", "Lusa"};
        java.time.format.DateTimeFormatter f = java.time.format.DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", new java.util.Locale("id"));
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < 9; i++) b.append(i == 0 ? "" : ", ").append(i < 4 ? name[i] : i - 1 + " hari lagi").append(" ").append(f.format(today.plusDays(i - 1)));
        return b.toString();
    }

    private static String plain(String s) {
        s = " " + s.toLowerCase(Locale.ROOT).replaceAll("[,!?]", " ").replaceAll("\\s+", " ").trim() + " ";
        for (int i = 2; i < 10; i++) s = s.replace(" " + NUMBERS[i] + " belas ", " " + (10 + i) + " ").replace(" " + NUMBERS[i] + " puluh ", " " + 10 * i + " ");
        for (int i = 0; i < NUMBERS.length; i++) s = s.replace(" " + NUMBERS[i] + " ", " " + i + " ");
        for (int i = 0; i < ENGLISH.length; i++) s = s.replace(" " + ENGLISH[i] + " ", " " + i + " ");
        s = s.replaceAll(" (\\d+)(am|pm) ", " $1 $2 ").replaceAll(" ([2-9]0) ([1-9]) ", " $1+$2 ");
        Matcher m = Pattern.compile("(\\d0)\\+(\\d)").matcher(s);
        StringBuffer b = new StringBuffer();
        while (m.find()) m.appendReplacement(b, "" + (Integer.parseInt(m.group(1)) + Integer.parseInt(m.group(2))));
        return m.appendTail(b).toString().trim();
    }

    /** Detik; 0 bila tidak terbaca. */
    static int span(String words) {
        String s = plain(words).replaceAll("\\b(an?|se)(?= ?(jam|menit|detik|hour|minute|second))", "1 ").replaceAll("  +", " ");
        s = s.replaceAll("\\b1 setengah jam\\b", "1.5 jam").replaceAll("(\\d+) setengah jam", "$1.5 jam").replaceAll("(\\d+) jam setengah", "$1.5 jam").replaceAll("(\\d+) and 1 half hours?", "$1.5 jam")
                .replaceAll("\\bsetengah jam\\b|\\bhalf 1 hour\\b|\\bhalf an hour\\b", "30 menit").replaceAll("\\b(seperempat jam|1 quarter (of 1 )?hour)\\b", "15 menit").replaceAll("setengah menit", "30 detik");
        Matcher m = Pattern.compile("(\\d+(?:[.,]\\d+)?) ?(jam|menit|mnt|detik|dtk|hours?|minutes?|mins?|seconds?|secs?)\\b").matcher(s);
        double all = 0;
        while (m.find()) {
            String u = m.group(2);
            all += Double.parseDouble(m.group(1).replace(',', '.')) * (u.startsWith("j") || u.startsWith("h") ? 3600 : u.startsWith("m") ? 60 : 1);
        }
        return all > Integer.MAX_VALUE ? 0 : (int) Math.round(all);
    }

    /** Jamnya; null bila tidak ada. near: jam tanpa keterangan ("jam 4") dibaca sebagai yang berikutnya sesudah ini. */
    static LocalTime clock(String words, LocalTime near) {
        String s = plain(words).replaceAll("\\btanggal \\d+\\b|\\b\\d+ (" + String.join("|", MONTHS) + ")[a-z]*( \\d{4})?", " ").replaceAll("\\s+", " ").trim();
        int h, m = 0;
        Matcher x;
        if ((x = Pattern.compile("setengah (\\d{1,2})\\b").matcher(s)).find()) {
            h = Integer.parseInt(x.group(1)) - 1;
            m = 30;
        } else if ((x = Pattern.compile("(\\d{1,2}) lewat (\\d{1,2}|seperempat)|(\\d{1,2}) kurang (\\d{1,2}|seperempat)").matcher(s)).find()) {
            boolean past = x.group(1) != null;
            String by = past ? x.group(2) : x.group(4);
            int n = by.equals("seperempat") ? 15 : Integer.parseInt(by);
            h = Integer.parseInt(past ? x.group(1) : x.group(3)) - (past ? 0 : 1);
            m = past ? n : 60 - n;
        } else if ((x = Pattern.compile("\\b(\\d{1,2})[.:](\\d{2})\\b").matcher(s)).find()) {
            h = Integer.parseInt(x.group(1));
            m = Integer.parseInt(x.group(2));
        } else if ((x = Pattern.compile("(?:jam|pukul|at) (\\d{1,2})\\b").matcher(s)).find() || (x = Pattern.compile("\\b(\\d{1,2}) " + PART + "\\b").matcher(s)).find()
                || (x = Pattern.compile("^(\\d{1,2})$").matcher(s)).find()) h = Integer.parseInt(x.group(1));
        else if (s.contains("tengah malam") || s.contains("midnight")) return LocalTime.MIDNIGHT;
        else if (s.matches(".*\\bnoon\\b.*")) return LocalTime.NOON;
        else return null;
        if (h < 0) h += 12;
        if (h > 23 || m > 59) return h == 24 && m == 0 ? LocalTime.MIDNIGHT : null;
        Matcher p = Pattern.compile("\\b" + PART + "( |$)").matcher(s);
        String part = "";
        while (p.find()) part = p.group(1);
        if (h <= 12) switch (part) {
            case "pagi": case "subuh": case "dini hari": case "am": case "a.m.": case "in the morning":
                if (h == 12) h = 0;
                break;
            case "siang":
                if (h < 10) h += 12;
                break;
            case "sore": case "petang": case "pm": case "p.m.": case "in the afternoon": case "in the evening":
                if (h < 12) h += 12;
                break;
            case "malam": case "at night":
                if (h == 12) h = 0;
                else if (h >= 5) h += 12;  // "jam 2 malam" = dini hari
                break;
            default:
                if (near != null && h > 0 && h < 12 && !LocalTime.of(h, m).isAfter(near) && LocalTime.of(h + 12, m).isAfter(near)) h += 12;
        }
        return LocalTime.of(h % 24, m);
    }

    /** Waktu yang dimaksud, selalu sesudah now; null bila jamnya tidak terbaca. */
    static LocalDateTime when(String words, LocalDateTime now) {
        String s = plain(words);
        Matcher x;
        if (Pattern.compile("\\blagi\\b|\\bin (an? )?\\d*|\\bfrom now\\b").matcher(s).find() && !Pattern.compile("\\b(jam|pukul) \\d").matcher(s).find()) {
            int n = span(s);
            if (n > 0) return now.plusSeconds(n);
        }
        LocalDateTime d = null;
        boolean fixed = true, week = false;
        if (s.matches(".*\\b(besok lusa|lusa|day after tomorrow)\\b.*")) d = now.plusDays(2);
        else if (s.matches(".*\\b(besok|bsk|tomorrow)\\b.*")) d = now.plusDays(1);
        else if ((x = Pattern.compile("\\b(\\d+) hari lagi|\\bin (\\d+) days").matcher(s)).find()) d = now.plusDays(Math.min(3660, Long.parseLong(x.group(1) != null ? x.group(1) : x.group(2))));
        else if (s.matches(".*\\b(minggu depan|next week)\\b.*") && !s.matches(".*\\bhari minggu depan\\b.*")) d = now.plusDays(7);
        if (d == null || s.contains("minggu depan") || s.contains("next week")) for (int i = 0; i < 7; i++) {
            if (i == 6 && s.contains("minggu depan") && !s.contains("hari minggu")) continue;
            if (!Pattern.compile("\\b(" + DAYS[i] + ")\\b").matcher(s).find()) continue;
            int far = (DayOfWeek.of(i + 1).getValue() - now.getDayOfWeek().getValue() + 7) % 7;
            d = now.plusDays(far);
            week = far == 0;
        }
        if (d == null) for (int i = 0; i < 12; i++) if ((x = Pattern.compile("\\b(\\d{1,2}) (" + MONTHS[i] + ")[a-z]*(?: (\\d{4}))?\\b").matcher(s)).find()) {
            int y = x.group(3) == null ? now.getYear() : Integer.parseInt(x.group(3)), day = Integer.parseInt(x.group(1));
            if (day < 1 || day > YearMonth.of(y, i + 1).lengthOfMonth()) return null;
            d = now.withDayOfMonth(1).withYear(y).withMonth(i + 1).withDayOfMonth(day);
            if (x.group(3) == null && d.toLocalDate().isBefore(now.toLocalDate())) d = d.plusYears(1);
        }
        if (d == null && (x = Pattern.compile("\\b(?:tanggal|tgl) (\\d{1,2})\\b").matcher(s)).find()) {
            int day = Integer.parseInt(x.group(1));
            if (day < 1 || day > 31) return null;
            LocalDateTime m = now.withDayOfMonth(1);
            if (day < now.getDayOfMonth()) m = m.plusMonths(1);
            while (day > YearMonth.from(m).lengthOfMonth()) m = m.plusMonths(1);
            d = m.withDayOfMonth(day);
        }
        if (d == null) {
            d = now;
            fixed = false;
        }
        boolean today = d.toLocalDate().equals(now.toLocalDate());
        LocalTime t = clock(words, today ? now.toLocalTime() : null);
        if (t == null) return null;
        // "besok sore jam 4": keterangan waktunya bisa jauh dari angkanya, dan itu sudah dibaca clock().
        LocalDateTime at = d.toLocalDate().atTime(t);
        if (!at.isAfter(now)) at = week ? at.plusDays(7) : fixed && !today ? at : at.plusDays(1);
        return at.isAfter(now) ? at : null;
    }

    /** Hitungan biasa: + - * / ^ %, kurung. Titik ribuan dan kata "x" dimengerti. */
    static double count(String s) {
        String q = s.toLowerCase(Locale.ROOT).replaceAll("(?<=\\d)\\.(?=\\d{3}(\\D|$))", "").replace(',', '.').replace('×', '*').replace('÷', '/').replace(":", "/").replaceAll("(?<=[\\d) ])x(?=[\\d( ])", "*")
                .replaceAll("[^0-9+\\-*/^%().]", "");
        int[] at = {0};
        double v = sum(q, at);
        if (at[0] != q.length() || q.isEmpty() || Double.isNaN(v) || Double.isInfinite(v)) throw new IllegalArgumentException("Rumusnya tidak bisa dihitung.");
        return v;
    }

    private static boolean eat(String s, int[] at, char c) {
        if (at[0] >= s.length() || s.charAt(at[0]) != c) return false;
        at[0]++;
        return true;
    }

    private static double sum(String s, int[] at) {
        double v = times(s, at);
        while (true) {
            if (eat(s, at, '+')) v += times(s, at);
            else if (eat(s, at, '-')) v -= times(s, at);
            else return v;
        }
    }

    private static double times(String s, int[] at) {
        double v = power(s, at);
        while (true) {
            if (eat(s, at, '*')) v *= power(s, at);
            else if (eat(s, at, '/')) v /= power(s, at);
            else return v;
        }
    }

    private static double power(String s, int[] at) {
        if (eat(s, at, '-')) return -power(s, at);
        double v;
        if (eat(s, at, '(')) {
            if (at[0] > 200) return Double.NaN;
            v = sum(s, at);
            if (!eat(s, at, ')')) return Double.NaN;
        } else {
            int from = at[0];
            while (at[0] < s.length() && (Character.isDigit(s.charAt(at[0])) || s.charAt(at[0]) == '.')) at[0]++;
            try {
                v = Double.parseDouble(s.substring(from, at[0]));
            } catch (NumberFormatException e) {
                return Double.NaN;
            }
        }
        while (eat(s, at, '%')) v /= 100;
        return eat(s, at, '^') ? Math.pow(v, power(s, at)) : v;
    }
}
