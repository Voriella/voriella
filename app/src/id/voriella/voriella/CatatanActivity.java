package id.voriella.voriella;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Satu catatannya (diri.md atau ingatan.md): tampil rapi, dan baru menjadi Markdown bila diketuk ubah. */
public final class CatatanActivity extends Dasar {
    private static final String NAME = "nama", DRAFT = "isi";
    private static final Pattern HEAD = Pattern.compile("(#{1,6})\\s+(.*?)\\s*#*"), ITEM = Pattern.compile("(\\s*)(?:[-*+]|\\d+[.)])\\s+(.*)"),
            BOX = Pattern.compile("\\[([ xX])\\]\\s+(.*)"), KEY = Pattern.compile("\\**([^:*`]{2,32}?)\\**:\\**\\s+(\\S.*)");

    private String name;
    private LinearLayout body;
    private ScrollView scroll;
    private EditText field;  // null: sedang dibaca
    private ImageView edit;
    private LinearLayout keep;  // Batal dan Simpan: selalu terlihat, sepanjang apa pun catatannya
    private String was = "";

    static Intent of(Context c, String name) {
        return new Intent(c, CatatanActivity.class).putExtra(NAME, name);
    }

    static String title(String name) {
        return name.equals(AsistenDiri.NOTES[1]) ? Kata.t("Yang ia ingat") : Kata.t("Sifat dan kebiasaannya");
    }

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        name = AsistenDiri.NOTES[1].equals(getIntent().getStringExtra(NAME)) ? AsistenDiri.NOTES[1] : AsistenDiri.NOTES[0];
        edit = look.floating(R.drawable.asisten_ubah, Kata.t("Ubah"), v -> {
            if (!busy()) edit(was);
        });
        head(title(name), Kata.t("Dibacanya di awal tiap percakapan"), edit);
        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        keep = new LinearLayout(this);
        keep.setPadding(look.dp(16), look.dp(10), look.dp(16), look.dp(12));
        keep.addView(look.pill(Kata.t("Batal"), false, v -> onBackPressed()), new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1);
        p.leftMargin = look.dp(10);
        keep.addView(look.pill(Kata.t("Simpan"), true, v -> save()), p);
        root.addView(keep, new LinearLayout.LayoutParams(-1, -2));
        was = AsistenDiri.get(this).note(name);
        String draft = saved == null ? null : saved.getString(DRAFT);
        if (draft == null) read();
        else edit(draft);
    }

    @Override
    protected void onSaveInstanceState(Bundle b) {
        super.onSaveInstanceState(b);
        if (field != null) b.putString(DRAFT, field.getText().toString());
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (field != null) return;
        was = AsistenDiri.get(this).note(name);
        read();
    }

    private void fresh() {
        body = look.column();
        body.setPadding(look.dp(16), look.dp(4), look.dp(16), look.dp(field == null ? 24 : 0));
        scroll.removeAllViews();
        scroll.addView(body, new ScrollView.LayoutParams(-1, -2));
    }

    // ---- Dibaca ----

    private void read() {
        field = null;
        edit.setVisibility(View.VISIBLE);
        keep.setVisibility(View.GONE);
        fresh();
        if (was.trim().isEmpty()) {
            TextView t = look.text(AsistenDiri.get(this).installed() ? Kata.f("Masih kosong. {0} mengisinya sendiri selama kalian bercakap, dan kamu juga boleh menulis di sini.", AsistenAgen.NAME)
                    : Kata.f("{0} belum punya ingatan. Siapkan dulu ruang kerjanya.", AsistenAgen.NAME), 16, look.text2, false);
            t.setLineSpacing(0, 1.2f);
            t.setPadding(look.dp(4), look.dp(16), look.dp(4), 0);
            body.addView(t);
            edit.setVisibility(AsistenDiri.get(this).installed() ? View.VISIBLE : View.GONE);
        }
        write(was);
        List<File> old = AsistenDiri.get(this).old(name);
        if (old.isEmpty()) return;
        LinearLayout b = look.box();
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = look.dp(28);
        body.addView(b, p);
        b.addView(look.row(R.drawable.asisten_jam, look.gold, Kata.t("Versi lama"), Kata.f("{0} tersimpan", old.size()), look.icon(R.drawable.asisten_maju, look.text2, 20), v -> older(old)));
    }

    private void older(List<File> old) {
        if (busy()) return;
        Lembar pick = sheet(Kata.t("Versi lama")).text(Kata.t("Yang dipilih dibuka untuk diubah, dan baru berlaku setelah kamu simpan."));
        for (File f : old) pick.choice(AsistenJadwal.time(Long.parseLong(f.getName().substring(name.length() + 1))), null, () -> {
            try {
                edit(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
            } catch (IOException ignored) {
                say(Kata.t("Versi itu tidak bisa dibaca."));
            }
        });
        pick.show();
    }

    /** Judul, butir, dan paragraf; butir yang berurutan sekelompok dalam satu kotak. */
    private void write(String note) {
        LinearLayout box = null;
        StringBuilder more = new StringBuilder();
        String[] lines = note.split("\n");
        boolean code = false;
        for (int i = 0; i <= lines.length; i++) {
            String l = i < lines.length ? lines[i] : "";
            Matcher m = HEAD.matcher(l.trim()), k = ITEM.matcher(l);
            boolean fence = l.trim().startsWith("```"), head = !code && m.matches(), item = !code && k.matches();
            if (more.length() > 0 && (head || item || fence || i == lines.length || !code && l.trim().isEmpty())) {
                paragraph(more.toString(), code);
                more.setLength(0);
                box = null;
            }
            if (fence) {
                code = !code;
                box = null;
            } else if (head) {
                box = null;
                boolean big = m.group(1).length() == 1;
                TextView t = look.text("", big ? 21 : 14, big ? look.text : look.text2, true);
                t.setText(look.styled(m.group(2)));
                t.setAccessibilityHeading(true);
                t.setPadding(look.dp(4), look.dp(big ? 14 : 22), look.dp(4), look.dp(8));
                body.addView(t);
            } else if (item) {
                if (box == null) {
                    box = look.box();
                    box.setPadding(0, look.dp(6), 0, look.dp(6));
                    body.addView(box);
                }
                item(box, Math.min(3, k.group(1).replace("\t", "  ").length() / 2), k.group(2));
            } else if (code || !l.trim().isEmpty()) more.append(more.length() == 0 ? "" : "\n").append(code ? l : l.trim());
        }
    }

    private void paragraph(String s, boolean code) {
        TextView t = look.text("", code ? 13.5f : 16, look.text, false);
        t.setText(code ? s : look.styled(s));
        if (code) {
            t.setTypeface(android.graphics.Typeface.MONOSPACE);
            t.setBackground(look.area(look.card, 14, true));
            t.setPadding(look.dp(14), look.dp(12), look.dp(14), look.dp(12));
        } else t.setPadding(look.dp(4), look.dp(4), look.dp(4), look.dp(4));
        t.setTextIsSelectable(true);
        t.setLineSpacing(0, 1.2f);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = p.bottomMargin = look.dp(6);
        body.addView(t, p);
    }

    private void item(LinearLayout box, int deep, String s) {
        LinearLayout r = new LinearLayout(this), two = look.column();
        r.setPadding(look.dp(16 + 18 * deep), look.dp(8), look.dp(16), look.dp(8));
        Matcher b = BOX.matcher(s), k = KEY.matcher(s);
        if (b.matches()) {
            boolean done = !b.group(1).equals(" ");
            ImageView i = look.icon(done ? R.drawable.asisten_cek : R.drawable.asisten_beres, done ? look.accent : look.text2, 18);
            ((LinearLayout.LayoutParams) i.getLayoutParams()).topMargin = look.dp(3);
            ((LinearLayout.LayoutParams) i.getLayoutParams()).rightMargin = look.dp(10);
            r.addView(i);
            two.addView(line(b.group(2), 16, done ? look.text2 : look.text, false));
        } else {
            View dot = new View(this);
            dot.setBackground(look.area(deep == 0 ? look.accent : look.text2, 3, false));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(look.dp(6), look.dp(6));
            p.topMargin = look.dp(9);
            p.rightMargin = look.dp(12);
            r.addView(dot, p);
            if (k.matches() && !k.group(1).contains("//")) {
                two.addView(line(k.group(1), 16, look.text, true));
                two.addView(line(k.group(2), 15, look.text2, false));
            } else two.addView(line(s, 16, look.text, false));
        }
        r.addView(two, new LinearLayout.LayoutParams(0, -2, 1));
        box.addView(r);
    }

    private TextView line(String s, float size, int color, boolean bold) {
        TextView t = look.text("", size, color, bold);
        t.setText(look.styled(s));
        t.setTextIsSelectable(true);
        t.setLineSpacing(0, 1.12f);
        return t;
    }

    // ---- Diubah ----

    private void edit(String what) {
        edit.setVisibility(View.GONE);
        keep.setVisibility(View.VISIBLE);
        fresh();
        ((ScrollView.LayoutParams) body.getLayoutParams()).height = -1;
        EditText e = field = new EditText(this);
        e.setTextColor(look.text);
        e.setHintTextColor(look.text2);
        e.setTypeface(look.face(false));
        e.setTextSize(16);
        e.setLineSpacing(0, 1.15f);
        e.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        e.setGravity(Gravity.TOP);
        e.setText(what);
        e.setHint(Kata.t("Masih kosong"));
        e.setBackground(look.area(look.empty, 16, true));
        e.setPadding(look.dp(16), look.dp(14), look.dp(16), look.dp(14));
        e.setContentDescription(title(name));
        body.addView(e, new LinearLayout.LayoutParams(-1, 0, 1));
    }

    private void save() {
        if (busy()) return;
        String what = field.getText().toString();
        HomeLook.keyboard(field, false);
        boolean[] kept = new boolean[1];
        later(() -> {
            AsistenDiri.get(this).write(name, what);
            kept[0] = true;
        }, Kata.t("Tersimpan."), () -> {
            if (!kept[0]) return;
            was = what;
            read();
        });
    }

    @Override
    public void onBackPressed() {
        if (field == null) {
            super.onBackPressed();
            return;
        }
        HomeLook.keyboard(field, false);
        if (field.getText().toString().equals(was)) read();
        else sheet(Kata.t("Buang perubahanmu?")).quiet(Kata.t("Lanjut mengubah"), null).main(Kata.t("Buang"), this::read).show();
    }
}
