package id.voriella.voriella;

import android.appwidget.AppWidgetManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.os.Bundle;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.List;

/** Satu rancangan widget, atau memilih isi widget yang baru dipasang. */
public final class WidgetActivity extends Dasar {
    private static final String NAME = "nama";
    private LinearLayout body;
    private int id;

    /** Dari widget di layar utama. */
    static Intent of(Context c, int id) {
        return new Intent(c, WidgetActivity.class).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    static Intent of(Context c, String name) {
        return new Intent(c, WidgetActivity.class).putExtra(NAME, name);
    }

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        head("Widget", Kata.f("Dibuat {0}", AsistenAgen.NAME), null);
        body = look.column();
        body.setPadding(look.dp(16), look.dp(8), look.dp(16), look.dp(24));
        ScrollView s = new ScrollView(this);
        s.addView(body);
        root.addView(s, new LinearLayout.LayoutParams(-1, 0, 1));
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
    }

    @Override
    protected void onResume() {
        super.onResume();
        draw();
    }

    private void draw() {
        body.removeAllViews();
        id = getIntent().getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, 0);
        String name = id != 0 ? Widget.name(this, id) : getIntent().getStringExtra(NAME);
        try {
            JSONObject d = name == null ? null : Widget.files(this).read(name);
            if (d != null) one(d);
            else if (id != 0) pick();
            else finish();
        } catch (IOException | JSONException | RuntimeException e) {
            say(Kata.t("Widget ini tidak bisa dibuka."));
            finish();
        }
    }

    private void ask(String s) {
        AsistenActivity.go(null);
        startActivity(AsistenActivity.of(this, s));
        finish();
    }

    private ImageView sample(JSONObject d, int most) {
        int[] dp = Widget.usual(this, d.optString("ukuran"));
        float s = Math.min(1f, most / (float) dp[0]) * getResources().getDisplayMetrics().density;
        int w = Math.round(dp[0] * s), h = Math.round(dp[1] * s);
        ImageView v = new ImageView(this);
        v.setAdjustViewBounds(true);
        try {
            WidgetLukis.Hasil r = WidgetLukis.paint(this, d, Widget.live(this, d.optString("nama")), w, h, null);
            Bitmap b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            WidgetLukis.show(new Canvas(b), r, 0, 0, 0);
            v.setImageBitmap(b);
            v.setContentDescription(d.optString("judul") + ". " + r.words);
        } catch (JSONException | RuntimeException e) {
            v.setContentDescription(d.optString("judul"));
        }
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.gravity = android.view.Gravity.CENTER_HORIZONTAL;
        p.topMargin = look.dp(12);
        p.bottomMargin = look.dp(12);
        v.setLayoutParams(p);
        return v;
    }

    private void one(JSONObject d) {
        String name = d.optString("nama"), title = d.optString("judul");
        body.addView(look.group(title));
        body.addView(sample(d, 328));
        LinearLayout box = look.box();
        body.addView(box);
        if (id == 0) box.addView(look.row(Kata.t("Pasang di layar utama"), null, null, v -> {
            if (!Widget.pin(this, d)) sheet(Kata.t("Pasang dari layar utama")).text(Kata.f("Tahan bagian kosong di layar utama, pilih Widget, lalu cari {0}. Sesudah dipasang, ketuk widgetnya untuk memilih “{1}”.", AsistenAgen.NAME, title)).main(Kata.t("Mengerti"), null).show();
        }));
        box.addView(look.row(Kata.t("Minta diubah"), Kata.t("Tulis apa yang mau diganti"), null, v -> ask(Kata.f("Ubah widget “{0}”: ", title))));
        try {
            if (d.getJSONArray("segar").length() > 0) box.addView(look.row(Kata.t("Segarkan sekarang"), null, null, v -> {
                try {
                    Widget.refresh(getApplicationContext(), d, true);
                    say(Kata.t("Sedang disegarkan."));
                } catch (JSONException ignored) {
                }
            }));
        } catch (JSONException ignored) {
        }
        if (id != 0) box.addView(look.row(Kata.t("Ganti isinya"), Kata.t("Tampilkan widget lain di tempat ini"), null, v -> {
            body.removeAllViews();
            pick();
        }));
        if (Widget.files(this).hasOld(name)) box.addView(look.row(Kata.t("Tukar dengan versi sebelumnya"), null, null, v -> {
            try {
                Widget.files(this).back(name);
                Widget.all(this, name);
                draw();
            } catch (IOException | JSONException e) {
                say(Kata.t("Versi sebelumnya tidak bisa dibaca."));
            }
        }));
        box.addView(look.row(Kata.t("Hapus rancangan"), Kata.t("Isinya ikut terhapus"), null, v -> sheet(Kata.f("Hapus widget “{0}”?", title)).text(Kata.t("Isinya ikut terhapus dan tidak bisa dikembalikan. Tempatnya di layar utama menjadi kosong.")).quiet(Kata.t("Jangan hapus"), null).main(Kata.t("Hapus"), () -> {
            Widget.forget(getApplicationContext(), name);
            finish();
        }).show()));
    }

    private void pick() {
        List<JSONObject> all = Widget.files(this).all();
        body.addView(look.group(Kata.t("Pilih isi widget ini")));
        for (JSONObject d : all) {
            LinearLayout box = look.box();
            box.addView(sample(d, 240));
            box.addView(look.row(d.optString("judul"), null, null, v -> put(d)));
            box.setOnClickListener(v -> put(d));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
            p.topMargin = look.dp(10);
            body.addView(box, p);
        }
        LinearLayout box = look.box();
        box.addView(look.row(R.drawable.home_tambah, look.accent, Kata.t("Minta widget baru"), Kata.t("Ceritakan yang kamu mau"), null, v -> ask(Kata.t("Buatkan widget "))));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = look.dp(10);
        body.addView(box, p);
    }

    private void put(JSONObject d) {
        Widget.assign(this, id, d.optString("nama"));
        Widget.draw(this, id, true);
        Widget.due(getApplicationContext());
        finish();
    }
}
