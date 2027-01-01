package id.voriella.voriella;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.widget.LinearLayout;
import android.widget.Toast;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/** Satu layar buatan Voriella. Kepala dan menunya asli, supaya selalu jelas layar siapa ini dan selalu ada jalan keluarnya. */
public final class LayarActivity extends Dasar {
    private static final String NAME = "nama";
    /** Tombol yang diketuk, untuk AsistenActivity: {tampil, kirim}. Lewat sini dan bukan Intent, supaya aplikasi lain tidak bisa menitipkannya. */
    static volatile String[] tapped;

    private final ThreadPoolExecutor work = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(6));
    private LayarBerkas files;
    private JSONObject page;
    private LayarWeb web;
    private android.widget.TextView title;
    private boolean front;
    private static final int PICK = 7;
    private android.webkit.ValueCallback<android.net.Uri[]> picking;

    static Intent of(Context c, String name) {
        return new Intent(c, LayarActivity.class).putExtra(NAME, name);
    }

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        files = new LayarBerkas(getFilesDir());
        title = head("", Kata.f("Dibuat {0}", AsistenAgen.NAME), look.button(R.drawable.layar_menu, Kata.t("Menu layar"), look.text2, 48, v -> menu()));
        show();
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        if (web != null) web.save();
        setIntent(i);
        show();
    }

    private void show() {
        try {
            page = files.read(getIntent().getStringExtra(NAME));
            if (page == null) {
                finish();
                return;
            }
            title.setText(page.optString("judul"));
            if (web == null) {
                web = new LayarWeb(this, this::said);
                web.pick = this::pick;
                root.addView(web, new LinearLayout.LayoutParams(-1, 0, 1));
            }
            web.open(page, false);
            int k = LayarWeb.color(page);
            boolean light = k != 0 && android.graphics.Color.luminance(k) > .4;
            if (k == 0) all.setBackground(look.backdrop());
            else all.setBackgroundColor(k);
            ink(root.getChildAt(0), light);
            getWindow().getDecorView().setSystemUiVisibility(light ? getWindow().getDecorView().getSystemUiVisibility() | android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR : getWindow().getDecorView().getSystemUiVisibility() & ~android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR);
        } catch (Exception e) {
            Log.w("Voriella", "layar", e);
            Toast.makeText(this, Kata.t("Layar ini tidak bisa dibuka."), Toast.LENGTH_LONG).show();
            finish();
        }
    }

    /** Kepala layarnya terbaca di atas warna yang dipilih Voriella. */
    private void ink(android.view.View v, boolean light) {
        int dark = 0xFF1D1726;
        if (v instanceof android.view.ViewGroup) for (int i = 0; i < ((android.view.ViewGroup) v).getChildCount(); i++) ink(((android.view.ViewGroup) v).getChildAt(i), light);
        else if (v instanceof android.widget.TextView) {
            v.setAlpha(v == title ? 1 : .75f);
            ((android.widget.TextView) v).setTextColor(light ? dark : look.text);
        } else if (v instanceof android.widget.ImageView) {
            ((android.widget.ImageView) v).setColorFilter(light ? dark : look.text);
            v.setBackground(look.touch(look.area(light ? 0x33FFFFFF : 0x24FFFFFF, 23, false), 23));
        }
    }

    /** Voriella bisa mengubahnya selagi pengguna di layar lain. */
    @Override
    protected void onResume() {
        super.onResume();
        front = true;
        if (web != null) web.onResume();
        try {
            JSONObject now = files.read(page.getString("nama"));
            if (now == null) finish();
            else if (now.optLong("versi") != page.optLong("versi")) show();
        } catch (IOException | RuntimeException | JSONException e) {
            finish();
        }
    }

    @Override
    protected void onPause() {
        front = false;
        if (web != null) {
            web.save();
            web.onPause();
        }
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        work.shutdownNow();
        if (web != null) web.close();
        super.onDestroy();
    }

    /** Pemilih berkas milik Android: layarnya hanya menerima yang dipilih, bukan izin membaca penyimpanan. */
    private void pick(android.webkit.ValueCallback<android.net.Uri[]> back, String[] types, boolean many) {
        picked(null);
        if (!front) {
            back.onReceiveValue(null);
            return;
        }
        picking = back;
        String[] mime = LayarBerkas.mime(types);
        Intent i = new Intent(Intent.ACTION_GET_CONTENT).addCategory(Intent.CATEGORY_OPENABLE).setType(mime.length == 1 ? mime[0] : "*/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE, many);
        if (mime.length > 1) i.putExtra(Intent.EXTRA_MIME_TYPES, mime);
        try {
            startActivityForResult(i, PICK);
        } catch (android.content.ActivityNotFoundException e) {
            picked(null);
            Toast.makeText(this, Kata.t("Tidak ada pemilih file di HP ini."), Toast.LENGTH_LONG).show();
        }
    }

    private void picked(android.net.Uri[] got) {
        android.webkit.ValueCallback<android.net.Uri[]> b = picking;
        picking = null;
        if (b != null) b.onReceiveValue(got);
    }

    @Override
    protected void onActivityResult(int asked, int code, Intent i) {
        super.onActivityResult(asked, code, i);
        if (asked != PICK) return;
        java.util.List<android.net.Uri> got = new java.util.ArrayList<>();
        if (code == RESULT_OK && i != null) {
            android.content.ClipData c = i.getClipData();
            for (int n = 0; c != null && n < c.getItemCount(); n++) got.add(c.getItemAt(n).getUri());
            if (got.isEmpty()) got.add(i.getData());
        }
        // Hanya content://: file:// dari aplikasi lain bisa menunjuk ke berkas milik Voriella sendiri.
        got.removeIf(u -> u == null || !"content".equals(u.getScheme()) || String.valueOf(u.getAuthority()).contains(getPackageName()));
        picked(got.isEmpty() ? null : got.toArray(new android.net.Uri[0]));
    }

    private void said(JSONObject o) {
        try {
            switch (o.optString("t")) {
                case "simpan":
                    files.data(page.getString("nama"), page.optLong("versi"), o.getJSONObject("data"));
                    break;
                case "panggil":
                    call(o);
                    break;
                case "aksi":
                    if (!front || page.has("halaman") && !web.touched()) break;
                    String s = o.optString("pesan");
                    tapped = new String[] {page.optString("judul") + ": " + (s.isEmpty() ? o.optString("nama") : s), LayarBerkas.tapped(page, o)};
                    web.save();
                    startActivity(new Intent(this, AsistenActivity.class));
                    break;
                case "tautan":
                    String to = o.getString("ke");
                    if (front && to.matches("(?i)https?://.{1,2000}") && web.touched()) link(to);
                    break;
                case "mati":
                    LayarWeb w = web;
                    web = null;
                    w.close();
                    Toast.makeText(this, Kata.t("Layar ini berhenti. Buka lagi."), Toast.LENGTH_LONG).show();
                    finish();
                    break;
                default:
            }
        } catch (IOException | JSONException e) {
            Toast.makeText(this, Kata.f("Perubahan di layar ini tidak bisa disimpan. {0}", (e.getMessage() == null ? "" : e.getMessage())), Toast.LENGTH_LONG).show();
        }
    }

    private void call(JSONObject o) throws JSONException {
        int id = o.getInt("id");
        JSONObject r = new JSONObject();
        if (!o.optString("apa").equals("alat")) {
            web.answer(id, r.put("nilai", LayarWeb.phone(this)));
            return;
        }
        try {
            work.execute(() -> {
                try {
                    try {
                        r.put("nilai", LayarWeb.tool(this, o.optString("alat"), o.opt("masukan")));
                    } catch (Exception e) {
                        r.put("galat", e.getMessage() == null ? e.toString() : e.getMessage());
                    }
                } catch (JSONException ignored) {
                }
                runOnUiThread(() -> {
                    if (web != null) web.answer(id, r);
                });
            });
        } catch (RejectedExecutionException e) {
            web.answer(id, r.put("galat", Kata.t("Terlalu banyak yang sedang berjalan. Coba lagi sebentar.")));
        }
    }

    /** Alamatnya diperlihatkan dulu: ia bisa membawa isi layar ini keluar. */
    private void link(String to) {
        sheet(Kata.t("Buka di peramban?")).text(to).quiet(Kata.t("Jangan buka"), null).main(Kata.t("Buka"), () -> browse(to)).show();
    }

    private void menu() {
        String name = page.optString("nama");
        Lembar l = sheet(page.optString("judul"));
        l.choice(Kata.t("Minta diubah"), Kata.t("Tulis apa yang mau diganti"), () -> startActivity(AsistenActivity.of(this, Kata.f("Ubah layar “{0}”: ", page.optString("judul")))));
        if (files.hasOld(name)) l.choice(Kata.t("Tukar dengan versi sebelumnya"), null, () -> {
            try {
                files.back(name);
                show();
            } catch (IOException | JSONException e) {
                say(Kata.t("Versi sebelumnya tidak bisa dibaca."));
            }
        });
        l.choice(Kata.t("Hapus layar"), Kata.t("Isinya ikut terhapus"), () -> sheet(Kata.f("Hapus layar “{0}”?", page.optString("judul"))).text(Kata.t("Isinya ikut terhapus dan tidak bisa dikembalikan.")).quiet(Kata.t("Jangan hapus"), null).main(Kata.t("Hapus"), () -> {
            files.delete(name);
            finish();
        }).show()).show();
    }
}
