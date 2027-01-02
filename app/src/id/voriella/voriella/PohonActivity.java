package id.voriella.voriella;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Outline;
import android.content.Context;
import android.os.Bundle;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.text.DateFormat;
import java.util.Date;

/** Pohon evolusi: memilih yang dipakai, menumbuhkan cabang, mengubah, dan menghapus. */
public final class PohonActivity extends Dasar {
    static final String PROPOSAL = "usulan";

    private LinearLayout box;
    private Pohon tree;
    private PohonView view;
    private TextView hint;
    private ScrollView up;
    private HorizontalScrollView across;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        tree = new Pohon(getFilesDir());
        head(Kata.t("Pohon evolusi"), null, null);
        view = new PohonView(this, look, this::open);
        across = new HorizontalScrollView(this);
        across.setFillViewport(true);
        across.setHorizontalScrollBarEnabled(false);
        across.addView(view);
        up = new ScrollView(this);
        up.setFillViewport(true);
        up.setVerticalScrollBarEnabled(false);
        up.setVerticalFadingEdgeEnabled(true);
        up.setFadingEdgeLength(look.dp(40));
        up.addView(across);
        up.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != or - ol || b - t != ob - ot) v.post(() -> {
                view.room(r - l, b - t);
                v.post(this::aim);
            });
        });
        root.addView(up, new LinearLayout.LayoutParams(-1, 0, 1));
        hint = look.text("", 14.5f, look.text2, false);
        hint.setGravity(android.view.Gravity.CENTER);
        hint.setPadding(look.dp(32), look.dp(6), look.dp(32), look.dp(18));
        root.addView(hint);
        if (Renungan.can()) {
            box = look.box();
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
            p.setMargins(look.dp(16), 0, look.dp(16), look.dp(16));
            root.addView(box, p);
        }
        draw(true);
        if (saved == null && getIntent().getBooleanExtra(PROPOSAL, false)) proposal(this, this::automatic);
    }

    @Override
    protected void onResume() {
        super.onResume();
        automatic();
        Renungan.watching = this::automatic;
    }

    @Override
    protected void onPause() {
        Renungan.watching = null;
        super.onPause();
    }

    private void automatic() {
        if (box == null) return;
        box.removeAllViews();
        org.json.JSONObject o = Renungan.proposal(this);
        if (o != null) {
            box.addView(look.row(R.drawable.asisten_mekar, look.accent, o.optString("judul"), Kata.t("Usulan evolusi, menunggu jawabanmu"), null, v -> proposal(this, this::automatic)));
            box.addView(look.rule());
        }
        box.addView(look.row(R.drawable.asisten_ubah, look.rose, Kata.t("Evolusi otomatis"), automatic(this), null, v -> settings(this, this::automatic)));
    }

    // ---- Evolusi otomatis ----

    private static String often(int days) {
        return days == 1 ? Kata.t("Tiap hari") : days == 7 ? Kata.t("Tiap minggu") : Kata.f("Tiap {0} hari", days);
    }

    static String automatic(Context c) {
        int n = Renungan.every(c);
        return n == 0 ? Kata.t("Mati") : Renungan.proposal(c) != null ? Kata.t("Ada usulan, menunggu jawabanmu") : !AsistenSetelan.ready(c) ? Kata.t("Menunggu layanan AI dipilih") : AsistenSetelan.gemma(c) ? Kata.t("Berhenti selama memakai Gemma") : Renungan.running() ? Kata.t("Sedang meninjau") : often(n);
    }

    static void settings(Dasar a, Runnable then) {
        int now = Renungan.every(a);
        Lembar l = a.sheet(Kata.t("Evolusi otomatis")).text(Kata.f("{0} meninjau sendiri apakah aplikasinya perlu berubah supaya cocok dengan kebiasaanmu. Ia membaca ingatannya dan pesan-pesanmu sejak tinjauan terakhir, memeriksa versi baru, dan mencari cara yang lebih baik di internet.\n\nHasilnya paling banyak satu usulan. Kode baru diubah sesudah kamu setuju, dan hasilnya baru dipakai sesudah kamu memilihnya.\n\nTinjauan memakai kuota layanan AI-mu, dan pesan-pesan itu dikirim ke sana. Percakapan dengan Gemma tidak ikut dikirim.", AsistenAgen.NAME));
        for (int n : Renungan.EVERY) l.choice(often(n), n == now ? Kata.t("Dipakai sekarang") : null, () -> {
            Renungan.set(a, n);
            if (then != null) then.run();
        });
        if (now > 0 && Renungan.proposal(a) == null && !Renungan.running() && !AsistenSetelan.gemma(a) && AsistenSetelan.ready(a)) l.choice(Kata.t("Tinjau sekarang"), Kata.t("Perlu beberapa menit. Kamu dikabari bila ada usulan."), () -> Renungan.now(a));
        if (now > 0) l.choice(Kata.t("Matikan"), null, () -> {
            Renungan.set(a, 0);
            if (then != null) then.run();
        });
        l.main(Kata.t("Tutup"), null).show();
    }

    /** Isinya ditampilkan utuh: itulah yang dikerjakan bila disetujui. */
    static void proposal(Dasar a, Runnable then) {
        org.json.JSONObject o = Renungan.proposal(a);
        if (o == null) return;
        Renungan.seen(a);
        Pohon tree = new Pohon(a.getFilesDir());
        int id = o.optInt("titik");
        Pohon.Titik t = tree.get(id);
        if (id != 0 && t == null) {
            Renungan.answered(a, false);  // titik asalnya sudah dihapus
            if (then != null) then.run();
            return;
        }
        String v = Perbarui.version(a), what = o.optString("perubahan"), name = t == null ? Kata.f("{0} yang asli", AsistenAgen.NAME) : t.name;
        String send = (o.optString("cara").equals("gabung") ? Kata.f("Gabungkan versi {0} ke “{1}” (titik {2}). Semua yang pernah kuminta harus tetap ada.", v, name, id)
                : id == 0 ? Kata.t("Evolusikan dirimu dari yang asli: ") : Kata.f("Evolusikan dirimu dari “{0}” (titik {1}): ", name, id)).trim() + "\n\n" + what;
        a.sheet(o.optString("judul")).text(o.optString("alasan")).text(Kata.f("Yang berubah: {0}", what))
                .choice(Kata.t("Jangan usulkan lagi"), null, () -> {
                    Renungan.answered(a, true);
                    if (then != null) then.run();
                }).quiet(Kata.t("Nanti"), null).main(Kata.t("Setuju"), () -> {
                    if (a.busy()) return;
                    if (!AsistenSetelan.ready(a) || AsistenSetelan.gemma(a)) {
                        a.say(Kata.t("Evolusi memerlukan layanan AI di internet. Pilih dulu di Dirinya, Layanan AI."));
                        return;
                    }
                    Renungan.answered(a, false);
                    AsistenActivity.send(a, send);
                    if (a instanceof PohonActivity) a.finish();
                }).show();
    }

    private void aim() {
        float[] at = view.at();
        across.scrollTo(Math.round(at[0] - across.getWidth() / 2f), 0);
        up.scrollTo(0, Math.round(at[1] - up.getHeight() * .55f));
    }

    private void draw(boolean grows) {
        int n = tree.all().size();
        view.show(tree.all(), tree.active(), grows);
        hint.setText(n == 0 ? Kata.f("Ketuk {0} untuk menumbuhkan cabang pertama. Yang asli selalu ada di akarnya.", AsistenAgen.NAME) : Kata.t("Ketuk satu titik untuk memakai, mengubah, atau menumbuhkan cabang."));
    }

    private void open(int id) {
        Pohon.Titik t = tree.get(id);
        if (id != 0 && t == null) return;
        boolean now = tree.active() == id, leaf = tree.leaf(id), stale = now && tree.stale();
        String v = Perbarui.version(this), name = t == null ? Kata.f("{0} yang asli", AsistenAgen.NAME) : t.name;
        Lembar l = sheet(name);
        File f = tree.picture(id);
        Bitmap b = f.isFile() ? BitmapFactory.decodeFile(f.getPath()) : null;
        TextView more = look.text(t == null ? Kata.f("Versi {0}. Akar dari semuanya: tidak bisa diubah atau dihapus, jadi selalu ada tempat kembali.", v)
                : t.wish + "\n\n" + Kata.f("Versi {0}, {1}", t.base, DateFormat.getDateInstance(DateFormat.MEDIUM, Kata.locale()).format(new Date(t.changed))), 15.5f, look.text2, false);
        LinearLayout both = new LinearLayout(this);
        both.setGravity(android.view.Gravity.CENTER_VERTICAL);
        if (b != null) {
            ImageView i = new ImageView(this);
            i.setImageBitmap(b);
            i.setScaleType(ImageView.ScaleType.CENTER_CROP);
            i.setContentDescription(Kata.t("Tampilannya"));
            i.setClipToOutline(true);
            i.setOutlineProvider(new ViewOutlineProvider() {
                @Override
                public void getOutline(View x, Outline o) {
                    o.setRoundRect(0, 0, x.getWidth(), x.getHeight(), look.dp(14));
                }
            });
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(look.dp(78), look.dp(78) * b.getHeight() / b.getWidth());
            p.rightMargin = look.dp(16);
            both.addView(i, p);
        }
        both.addView(more, new LinearLayout.LayoutParams(0, -2, 1));
        l.view(both, 10);
        if (!now || stale) l.choice(stale ? Kata.t("Pakai perubahannya") : Kata.t("Pakai"), Kata.t("Aplikasinya dibuka ulang"), () -> use(this, id));
        else l.choice(Kata.t("Sedang dipakai"), null, () -> {
        });
        l.choice(Kata.t("Evolusi dari sini"), Kata.t("Menumbuhkan cabang baru"), () -> ask(id == 0 ? Kata.t("Evolusikan dirimu dari yang asli: ") : Kata.f("Evolusikan dirimu dari “{0}” (titik {1}): ", name, id)));
        if (t != null && !t.base.equals(v)) l.choice(Kata.f("Gabungkan versi {0}", v), leaf ? Kata.t("Yang pernah kamu minta tetap ada") : Kata.t("Menjadi cabang baru, karena titik ini punya anak"), () -> ask(Kata.f("Gabungkan versi {0} ke “{1}” (titik {2}). Semua yang pernah kuminta harus tetap ada.", v, name, id)));
        if (t != null && leaf) {
            l.choice(Kata.t("Ubah"), Kata.t("Mengganti titik ini"), () -> ask(Kata.f("Ubah evolusi “{0}” (titik {1}): ", name, id)));
            if (!now) l.choice(Kata.t("Hapus"), null, () -> sheet(Kata.f("Hapus {0}?", name)).text(Kata.t("Titik ini hilang dari pohonnya dan tidak bisa dikembalikan. Ingatan dan percakapan tidak tersentuh.")).quiet(Kata.t("Batal"), null).main(Kata.t("Hapus"), () -> later(() -> tree.remove(id), null, () -> draw(false))).show());
        }
        l.show();
    }

    private void ask(String what) {
        AsistenActivity.go(null);
        startActivity(AsistenActivity.of(this, what));
        finish();
    }

    /** Berlaku sesudah aplikasinya menyala lagi, jadi ruangnya dipadamkan dulu. */
    static void use(Dasar a, int id) {
        if (a.busy()) return;
        boolean[] done = new boolean[1];
        a.later(() -> {
            AsistenDiri.get(a).stop();
            new Pohon(a.getFilesDir()).use(id);
            done[0] = true;
        }, null, () -> {
            if (done[0]) GantiActivity.go(a);
        });
    }
}
