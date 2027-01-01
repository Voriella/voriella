package id.voriella.voriella;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** Pekerjaan untuk satu permintaan: satu daftar tipis yang bergerak, dan terlipat sesudah selesai. Perintah aslinya selalu bisa dilihat. */
final class KartuLangkah extends LinearLayout {
    private static final int RECENT = 5, LONGEST = 1500;

    private final HomeLook look;
    final JSONObject saved;  // {"j":"langkah","daftar":[{apa,isi,hasil,ms}],"ms"}
    private final JSONArray list;
    private final TextView title, time, more;
    private final ImageView arrow;
    private final LinearLayout rows;
    private boolean open, detail, running;
    private long from;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            if (!running) return;
            time.setText(Langkah.time(SystemClock.elapsedRealtime() - from));
            postDelayed(this, 1000);
        }
    };

    KartuLangkah(HomeLook look, JSONObject saved) throws JSONException {
        super(look.c);
        this.look = look;
        this.saved = saved;
        if (!saved.has("daftar")) saved.put("j", "langkah").put("daftar", new JSONArray());
        list = saved.getJSONArray("daftar");
        from = SystemClock.elapsedRealtime() - saved.optLong("ms");
        setOrientation(VERTICAL);
        LinearLayout head = new LinearLayout(look.c);
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setMinimumHeight(look.dp(44));
        head.addView(look.icon(R.drawable.asisten_beres, look.text2, 18));
        head.setBackground(look.touch(null, 20));
        title = look.text("", 14.5f, look.text2, false);
        title.setPadding(look.dp(9), 0, 0, 0);
        head.addView(title, new LayoutParams(0, -2, 1));
        time = look.text("", 14, look.text2, false);
        time.setPadding(look.dp(10), 0, look.dp(8), 0);
        time.setFontFeatureSettings("tnum");
        head.addView(time);
        arrow = look.icon(R.drawable.asisten_turun, look.text2, 18);
        head.addView(arrow);
        head.setOnClickListener(v -> {
            open = !open;
            draw();
        });
        addView(head);
        rows = look.column();
        rows.setPadding(0, look.dp(4), 0, 0);
        addView(rows);
        more = look.text("", 14, look.accent, true);
        more.setGravity(Gravity.CENTER_VERTICAL);
        more.setMinHeight(look.dp(46));
        more.setPadding(look.dp(27), 0, look.dp(16), 0);
        more.setBackground(look.touch(null, 20));
        more.setOnClickListener(v -> {
            detail = !detail;
            draw();
        });
        addView(more);
        draw();
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(tick);
        super.onDetachedFromWindow();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        removeCallbacks(tick);
        post(tick);
    }

    int size() {
        return list.length();
    }

    /** outcome null: baru mulai. */
    void step(String what, String isi, String outcome) throws JSONException {
        long now = SystemClock.elapsedRealtime();
        JSONObject o = null;
        for (int i = list.length() - 1; i >= 0 && o == null; i--) {
            JSONObject x = list.getJSONObject(i);
            if (!x.has("hasil") && x.getString("apa").equals(what)) o = x;
        }
        if (o == null) {
            // Yang ditolak tidak pernah mulai.
            list.put(o = new JSONObject().put("apa", what));
            if (isi != null) o.put("isi", isi.length() > LONGEST ? isi.substring(0, LONGEST) + "\n…" : isi);
            o.put("mulai", now);
            if (!running && outcome == null) {
                running = true;
                open = true;
                from = now - saved.optLong("ms");
                removeCallbacks(tick);
                post(tick);
            }
        }
        if (outcome != null) {
            o.put("hasil", outcome).put("ms", now - o.optLong("mulai", now));
            o.remove("mulai");
        }
        if (running) saved.put("ms", now - from);
        draw();
    }

    /** Selesai, atau dihentikan: yang belum berakhir tidak tampak masih berjalan. */
    void rest() throws JSONException {
        for (int i = 0; i < list.length(); i++) if (!list.getJSONObject(i).has("hasil")) list.getJSONObject(i).put("hasil", "terhenti");
        if (running) saved.put("ms", SystemClock.elapsedRealtime() - from);
        running = false;
        open = detail = false;
        draw();
    }

    /** Yang sekejap tidak perlu dihitung. */
    private static String brief(long ms) {
        return ms < 1000 ? "" : Langkah.time(ms);
    }

    private void draw() {
        int n = list.length(), bad = 0;
        String now = null;
        boolean any = false;
        for (int i = 0; i < n; i++) {
            JSONObject o = list.optJSONObject(i);
            any |= o.has("isi");
            if (!o.has("hasil")) now = o.optString("apa");
            else if (!o.optString("hasil").equals("selesai")) bad++;
        }
        title.setText(running && now != null ? now : n == 1 ? list.optJSONObject(0).optString("apa") + (bad > 0 ? ": " + Kata.t(list.optJSONObject(0).optString("hasil")) : "") : n == bad && n > 0 ? Kata.f("{0} langkah tidak selesai", n) : Kata.f("{0} langkah selesai{1}", (n - bad), (bad > 0 ? Kata.f(", {0} tidak", bad) : "")));
        time.setText(brief(saved.optLong("ms")));
        arrow.setRotation(open ? 180 : 0);
        ((View) title.getParent()).setContentDescription(title.getText() + (open ? Kata.t(". Lipat") : Kata.t(". Lihat langkahnya")));
        rows.removeAllViews();
        rows.setVisibility(open ? VISIBLE : GONE);
        more.setVisibility(open && any ? VISIBLE : GONE);
        more.setText(detail ? Kata.t("Sembunyikan perintah") : Kata.t("Lihat perintahnya"));
        if (!open) return;
        int first = running && !detail ? Math.max(0, n - RECENT) : 0;
        if (first > 0) rows.addView(line(Kata.f("{0} langkah sebelumnya", first), look.text2, false, "", 0, null));
        for (int i = first; i < n; i++) {
            JSONObject o = list.optJSONObject(i);
            String end = o.optString("hasil");
            boolean on = !o.has("hasil"), good = end.equals("selesai");
            rows.addView(line(o.optString("apa"), on ? look.text : look.text2, on, on ? "" : good ? brief(o.optLong("ms")) : Kata.t(end), on ? look.accent : good ? look.text2 : look.danger, detail ? o.optString("isi", null) : null));
        }
    }

    private View line(String what, int color, boolean strong, String end, int dot, String isi) {
        LinearLayout l = new LinearLayout(look.c), two = look.column(), top = new LinearLayout(look.c);
        View d = new View(look.c) {
            private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);

            @Override
            protected void onDraw(Canvas c) {
                if (dot == 0) return;
                p.setColor(dot);
                if (strong) {
                    // Busur yang berputar selagi langkahnya berjalan.
                    boolean moves = android.animation.ValueAnimator.areAnimatorsEnabled();
                    p.setStyle(Paint.Style.STROKE);
                    p.setStrokeWidth(look.dp(1.8f));
                    p.setStrokeCap(Paint.Cap.ROUND);
                    c.drawArc(look.dp(2), look.dp(3), look.dp(16), look.dp(17), moves ? SystemClock.uptimeMillis() % 1100 * 360 / 1100f : -90, 270, false, p);
                    if (moves) postInvalidateOnAnimation();
                } else c.drawCircle(look.dp(9), look.dp(10), look.dp(3), p);
            }
        };
        l.addView(d, new LayoutParams(look.dp(27), look.dp(20)));
        top.addView(look.text(what, 14.5f, color, false), new LayoutParams(0, -2, 1));
        TextView e = look.text(end, 13.5f, look.text2, false);
        e.setFontFeatureSettings("tnum");
        e.setPadding(look.dp(10), 0, 0, 0);
        top.addView(e);
        two.addView(top);
        if (isi != null) {
            TextView t = look.text(isi, 12.5f, look.text2, false);
            t.setTypeface(Typeface.MONOSPACE);
            t.setTextIsSelectable(true);
            t.setBackground(look.area(look.empty, 8, false));
            t.setPadding(look.dp(10), look.dp(8), look.dp(10), look.dp(8));
            LayoutParams p = new LayoutParams(-1, -2);
            p.topMargin = look.dp(6);
            two.addView(t, p);
        }
        l.addView(two, new LayoutParams(0, -2, 1));
        l.setPadding(0, 0, 0, look.dp(9));
        return l;
    }
}
