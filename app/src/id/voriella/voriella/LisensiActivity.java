package id.voriella.voriella;

import android.content.Intent;
import android.os.Bundle;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/** Lisensi aplikasi ini dan karya pihak lain di dalamnya. Teksnya ada di APK. */
public final class LisensiActivity extends Dasar {
    private static final String WHICH = "yang";
    /** Nama, lisensi, berkas. */
    private static final String[][] ALL = {
            {AsistenAgen.NAME, "GPL v3", "lisensi/GPL-3.0.txt"},
            {"gVisor", "Apache 2.0, BSD, MIT", "lisensi/gVisor.txt"},
            {"TinyASR", "Apache 2.0", "suara/TinyASR-LICENSE.txt"},
            {"LiteRT-LM", "Apache 2.0", "lisensi/LiteRT-LM.txt"},
            {"Silero VAD", "MIT", "lisensi/Silero-VAD.txt"},
            {"A2UI, Lit, Material Icons", "Apache 2.0, BSD, MIT", "lisensi/layar.txt"},
            {"Figtree", "OFL 1.1", "Figtree-OFL.txt"},
            {"Apache License 2.0", null, "lisensi/Apache-2.0.txt"}};

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        int which = getIntent().getIntExtra(WHICH, -1);
        boolean one = which >= 0 && which < ALL.length;
        head(one ? ALL[which][0] : Kata.t("Lisensi"), one ? ALL[which][1] : null, null);
        LinearLayout body = look.column();
        body.setPadding(look.dp(16), look.dp(4), look.dp(16), look.dp(24));
        ScrollView s = new ScrollView(this);
        s.addView(body);
        root.addView(s, new LinearLayout.LayoutParams(-1, 0, 1));
        if (one) read(body, ALL[which][2]);
        else list(body);
    }

    private void list(LinearLayout body) {
        LinearLayout box = null;
        for (int i = 0; i < ALL.length; i++) {
            if (i < 2) {
                body.addView(look.group(i == 0 ? Kata.t("Aplikasi ini") : Kata.t("Karya pihak lain di dalamnya")));
                body.addView(box = look.box());
            }
            int n = i;
            box.addView(look.row(ALL[i][0], ALL[i][1], look.icon(R.drawable.asisten_maju, look.text2, 20), v -> startActivity(new Intent(this, LisensiActivity.class).putExtra(WHICH, n))));
        }
        TextView t = look.text(Kata.t("Ubuntu dan mesin agen Pi (MIT) diunduh saat ruang kerja disiapkan, dengan lisensinya masing-masing."), 14, look.text2, false);
        t.setLineSpacing(0, 1.2f);
        t.setPadding(look.dp(4), look.dp(14), look.dp(4), 0);
        body.addView(t);
    }

    private void read(LinearLayout body, String file) {
        String all;
        try (InputStream in = getAssets().open(file)) {
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] b = new byte[16384];
            for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
            all = new String(o.toByteArray(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            say(Kata.t("Teksnya tidak bisa dibaca."));
            return;
        }
        // Beberapa bagian: satu TextView sepanjang ini lambat digambar.
        StringBuilder part = new StringBuilder();
        for (String p : all.replace("\r", "").split("\n[ \t]*\n")) {
            String tidy = flow(p);
            if (tidy.isEmpty()) continue;
            part.append(part.length() == 0 ? "" : "\n\n").append(tidy);
            if (part.length() > 3000) {
                add(body, part.toString());
                part.setLength(0);
            }
        }
        if (part.length() > 0) add(body, part.toString());
    }

    private void add(LinearLayout body, String s) {
        TextView t = look.text(s, 14, look.text, false);
        t.setLineSpacing(0, 1.2f);
        t.setPadding(look.dp(4), look.dp(12), look.dp(4), 0);
        t.setTextIsSelectable(true);
        body.addView(t);
    }

    /** Satu paragraf tanpa lipatan 80 hurufnya; baris pendek, seperti judul dan daftar nama, tetap sendiri. */
    static String flow(String p) {
        StringBuilder b = new StringBuilder();
        int last = 0;
        for (String l : p.split("\n")) {
            String t = l.trim();
            if (t.isEmpty() || t.matches("[=*-]{5,}")) continue;
            if (b.length() > 0) b.append(last > 50 ? ' ' : '\n');
            b.append(t);
            last = t.length();
        }
        return b.toString();
    }
}
