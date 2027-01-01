package id.voriella.voriella;

import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** Layar buatannya, dan percakapan yang bisa dibuka lagi. */
public final class DaftarActivity extends Dasar {
    private LinearLayout body, found;
    private EditText search;
    private int asked;  // pencarian yang terakhir diminta

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        head(Kata.t("Percakapan dan layar"), null, look.floating(R.drawable.asisten_baru, Kata.t("Percakapan baru"), v -> {
            AsistenActivity.go(null);
            finish();
        }));
        LinearLayout line = new LinearLayout(this);
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setBackground(look.area(look.card, 24, true));
        line.setPadding(look.dp(14), 0, look.dp(4), 0);
        line.addView(look.icon(R.drawable.asisten_cari, look.text2, 20));
        search = new EditText(this);
        search.setHint(Kata.t("Cari percakapan"));
        search.setHintTextColor(look.text2);
        search.setTextColor(look.text);
        search.setTypeface(look.face(false));
        search.setTextSize(16);
        search.setSingleLine();
        search.setBackground(null);
        search.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        search.setOnEditorActionListener((v, a, e) -> {
            HomeLook.keyboard(search, false);
            return true;
        });
        line.addView(search, new LinearLayout.LayoutParams(0, look.dp(48), 1));
        View clear = look.button(R.drawable.home_silang, Kata.t("Kosongkan"), look.text2, 44, v -> search.setText(""));
        clear.setVisibility(View.GONE);
        line.addView(clear);
        search.addTextChangedListener(new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void afterTextChanged(android.text.Editable s) {
                clear.setVisibility(s.length() == 0 ? View.GONE : View.VISIBLE);
                asked++;
                int now = asked;
                search.postDelayed(() -> {
                    if (now == asked) draw();
                }, 200);
            }
        });
        LinearLayout.LayoutParams at = new LinearLayout.LayoutParams(-1, -2);
        at.setMargins(look.dp(16), look.dp(6), look.dp(16), look.dp(2));
        root.addView(line, at);
        body = look.column();
        body.setPadding(look.dp(16), 0, look.dp(16), look.dp(24));
        ScrollView s = new ScrollView(this);
        s.setFocusableInTouchMode(true);  // papan ketik tidak muncul sendiri
        s.addView(body);
        root.addView(s, new LinearLayout.LayoutParams(-1, 0, 1));
    }

    @Override
    protected void onResume() {
        super.onResume();
        draw();
    }

    private void draw() {
        String q = search.getText().toString().trim();
        if (!q.isEmpty()) {
            find(q);
            return;
        }
        asked++;
        body.removeAllViews();
        body.addView(look.group(Kata.t("Layar buatannya")));
        LinearLayout row = null;
        List<JSONObject> pages = new LayarBerkas(getFilesDir()).all();
        for (int i = 0; i <= pages.size(); i++) {
            if (i % 2 == 0) {
                row = new LinearLayout(this);
                LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
                p.topMargin = look.dp(10);
                body.addView(row, p);
            }
            JSONObject o = i < pages.size() ? pages.get(i) : null;
            tile(row, i % 2, o == null ? Kata.t("Minta layar baru") : o.optString("judul"), o == null, v -> {
                if (o != null) startActivity(LayarActivity.of(this, o.optString("nama")));
                else {
                    AsistenActivity.go(null);
                    startActivity(AsistenActivity.of(this, Kata.t("Buatkan layar untuk ")));
                    finish();
                }
            });
        }
        if (row.getChildCount() == 1) {
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -1, 1);
            p.leftMargin = look.dp(10);
            row.addView(new View(this), p);
        }

        body.addView(look.group(Kata.t("Widget buatannya")));
        LinearLayout w = look.box();
        body.addView(w);
        for (JSONObject d : Widget.files(this).all()) w.addView(look.row(d.optString("judul"), Widget.placed(this, d.optString("nama")) == 0 ? Kata.t("Belum dipasang") : Kata.t("Di layar utama"), look.icon(R.drawable.asisten_maju, look.text2, 20),
                v -> startActivity(WidgetActivity.of(this, d.optString("nama")))));
        w.addView(look.row(R.drawable.home_tambah, look.accent, Kata.t("Minta widget baru"), Kata.t("Untuk layar utama HP"), null, v -> {
            AsistenActivity.go(null);
            startActivity(AsistenActivity.of(this, Kata.t("Buatkan widget ")));
            finish();
        }));

        body.addView(look.group(Kata.t("Percakapan")));
        chats(null, Kata.t("Belum ada. Percakapanmu akan tersimpan di sini."));
    }

    private void find(String q) {
        body.removeAllViews();
        body.addView(look.group(Kata.t("Percakapan")));
        chats(q, Kata.t("Tidak ada percakapan yang memuat kata itu."));
    }

    /** Dibaca di belakang layar: percakapannya bisa ratusan. q null: semuanya. */
    private void chats(String q, String none) {
        int now = ++asked;
        List<JSONObject> all = new ArrayList<>();
        LinearLayout at = found = look.column();
        body.addView(at);
        later(() -> all.addAll(q == null ? new Riwayat(getFilesDir()).all() : new Riwayat(getFilesDir()).find(q)), null, () -> {
            if (now != asked || at != found) return;
            if (all.isEmpty()) {
                at.addView(look.text(none, 15, look.text2, false));
                return;
            }
            LinearLayout box = look.box();
            at.addView(box);
            for (JSONObject o : all) {
                String part = o.optString("cuplikan"), day = when(o.optLong("kapan"));
                LinearLayout r = look.row(o.optString("judul"), part.isEmpty() ? day : day + "\n" + part, look.button(R.drawable.home_silang, Kata.t("Hapus percakapan"), look.text2, 44, v -> remove(o)), v -> {
                    AsistenActivity.go(o.optString("sesi"), q);
                    finish();
                });
                if (q != null) mark(r, q);
                box.addView(r);
            }
        });
    }

    /** Kata yang dicari berwarna di judul dan cuplikannya. */
    private void mark(LinearLayout row, String q) {
        LinearLayout two = (LinearLayout) row.getChildAt(0);
        for (int i = 0; i < two.getChildCount(); i++) {
            TextView t = (TextView) two.getChildAt(i);
            String low = Riwayat.plain(t.getText().toString());
            android.text.SpannableString s = new android.text.SpannableString(t.getText());
            for (String w : Riwayat.plain(q).split("\\s+"))
                for (int k = low.indexOf(w); k >= 0; k = low.indexOf(w, k + w.length())) s.setSpan(new android.text.style.ForegroundColorSpan(look.light), k, k + w.length(), 0);
            t.setText(s);
        }
    }

    private void tile(LinearLayout row, int column, String name, boolean ask, View.OnClickListener l) {
        LinearLayout t = look.column();
        t.setMinimumHeight(look.dp(104));
        t.setPadding(look.dp(14), look.dp(14), look.dp(14), look.dp(14));
        t.setBackground(look.touch(ask ? look.area(0, 20, true) : look.area(look.card, 20, true), 20));
        t.addView(look.chip(ask ? R.drawable.home_tambah : R.drawable.layar_daftar, ask ? look.accent : row.getChildCount() == 0 ? look.blue : look.gold));
        TextView s = look.text(name, 15, look.text, true);
        s.setMaxLines(2);
        s.setEllipsize(android.text.TextUtils.TruncateAt.END);
        s.setGravity(Gravity.BOTTOM);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, 0, 1);
        p.topMargin = look.dp(14);
        t.addView(s, p);
        t.setOnClickListener(l);
        p = new LinearLayout.LayoutParams(0, -1, 1);
        if (column == 1) p.leftMargin = look.dp(10);
        row.addView(t, p);
    }

    private void remove(JSONObject o) {
        if (busy()) return;
        String session = o.optString("sesi");
        sheet(Kata.t("Hapus percakapan ini?")).text(Kata.f("“{0}” akan hilang. Yang sudah dicatat {1} di ingatannya tetap ada.", o.optString("judul"), AsistenAgen.NAME)).quiet(Kata.t("Jangan hapus"), null).main(Kata.t("Hapus"), () -> {
            new Riwayat(getFilesDir()).delete(session);
            if (session.equals(AsistenActivity.shown)) AsistenActivity.go(null);
            draw();
            later(() -> AsistenDiri.get(this).drop(session), null, null);
        }).show();
    }

    private static String when(long t) {
        Calendar now = Calendar.getInstance(), then = Calendar.getInstance();
        then.setTimeInMillis(t);
        String clock = new SimpleDateFormat("HH.mm", Locale.ROOT).format(new Date(t));
        for (String day : new String[] {Kata.t("Hari ini"), Kata.t("Kemarin")}) {
            if (now.get(Calendar.YEAR) == then.get(Calendar.YEAR) && now.get(Calendar.DAY_OF_YEAR) == then.get(Calendar.DAY_OF_YEAR)) return day + ", " + clock;
            now.add(Calendar.DATE, -1);
        }
        return new SimpleDateFormat("d MMMM yyyy", Kata.locale()).format(new Date(t));
    }
}
