package id.voriella.voriella;

import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.tts.TextToSpeech;
import android.text.InputType;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.security.GeneralSecurityException;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.SynchronousQueue;

/** Beranda dan percakapan. Yang tampil disimpan di Riwayat; yang diingat mesinnya ada di ruangnya sendiri. */
public class AsistenActivity extends Dasar {
    private static final String QUESTION = "tanya", NEW = "", HINT = "Minta sesuatu";
    private static final int HEAR = 3;

    /** Sedang mengerjakan sesuatu untuk pengguna. */
    static volatile boolean working;
    /** Dari layar lain: percakapan yang harus dibuka, atau NEW. */
    private static volatile String next;
    /** Dipanggil namanya atau lewat gerakan asisten HP: yang langsung diminta, atau kosong bila harus didengarkan dulu. Null: tidak. Tidak lewat Intent, supaya aplikasi lain tidak bisa mengirimkan permintaan. */
    static volatile String called;
    /** Dipanggil dengan mengetuk karakternya: tidak menyahut "Ya?", langsung mendengarkan. */
    static volatile boolean hush;
    /** Layar penuhnya sedang terlihat. */
    static volatile boolean inFront;
    /** Percakapan yang sedang tampil. */
    static volatile String shown;

    private final Handler main = new Handler(Looper.getMainLooper());
    private LinearLayout talk, lit;
    private ScrollView scroll;
    private EditText field;
    private ImageView send, microphone;
    private LinearLayout bar, tabs, top, tray;  // tray: lampiran yang menunggu dikirim
    private final java.util.List<Lampiran> with = new java.util.ArrayList<>();
    private int reading;  // yang masih disalin
    private View left;  // mendorong namanya ke tengah selagi di kamar
    private Cahaya mark;
    private Karakter pet, body;  // yang duduk di atas kotak tulis, dan yang besar di kamar
    private TextView name, status, answer;
    private boolean home;  // beranda, belum ada percakapan
    private JSONArray history = new JSONArray(), items = new JSONArray();
    private boolean local;  // pernah dijawab Gemma
    private JSONObject said;  // jawaban yang sedang ditulis, di items
    private KartuLangkah steps;
    private AsistenPercakapan agent;  // yang sedang bekerja
    private SynchronousQueue<Boolean> waiting;
    private Lembar card;
    private boolean dying;
    private static boolean unheard;  // ada kartu yang tidak bisa dikabarkan karena izinnya belum ada
    private String asked;  // judul kartu yang menunggu jawaban
    private static boolean askedToTell;  // sekali tiap aplikasinya hidup: ditutup tanpa dijawab, permintaannya akan muncul lagi terus
    private volatile boolean front;
    private boolean aloud, spoken;  // aloud: jawabannya dibacakan
    private TextToSpeech voice;

    static Intent of(Context c, String question) {
        return new Intent(c, AsistenActivity.class).putExtra(QUESTION, question);
    }

    /** Membuka satu percakapan, atau yang baru bila null, begitu layar ini di depan lagi. */
    static void go(String session) {
        go(session, null);
    }

    /** words: digulir ke tempat pertama yang memuatnya. */
    static void go(String session, String words) {
        next = session == null ? NEW : session;
        seek = words;
    }

    /** Percakapan baru yang langsung dikirim: pengguna sudah menyetujui isinya di layar lain. */
    static void send(Context c, String what) {
        go(null);
        LayarActivity.tapped = new String[] {what, what};
        c.startActivity(new Intent(c, AsistenActivity.class));
    }

    private static String seek;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        FrameLayout stage = new FrameLayout(this) {
            @Override
            protected void onMeasure(int w, int h) {
                if (small()) {
                    // Setinggi isinya, paling banyak separuh layar: aplikasi di belakangnya tetap terlihat.
                    int free = View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED), most = Math.min(View.MeasureSpec.getSize(h), getResources().getDisplayMetrics().heightPixels / 2);
                    bar.measure(w, free);
                    talk.measure(w, free);
                    h = View.MeasureSpec.makeMeasureSpec(Math.min(most, home ? bar.getMeasuredHeight() : Math.max(bar.getMeasuredHeight(), talk.getMeasuredHeight())), View.MeasureSpec.EXACTLY);
                }
                super.onMeasure(w, h);
            }
        };
        root.addView(stage, small() ? new LinearLayout.LayoutParams(-1, -2) : new LinearLayout.LayoutParams(-1, 0, 1));
        talk = look.column();
        talk.setClipChildren(false);
        scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setVerticalFadingEdgeEnabled(true);
        scroll.setFadingEdgeLength(look.dp(64));
        scroll.addView(talk);
        stage.addView(scroll, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout head = new LinearLayout(this), who = new LinearLayout(this), two = look.column();
        top = head;
        head.setGravity(Gravity.CENTER_VERTICAL);
        head.setPadding(look.dp(12), look.dp(6), look.dp(12), look.dp(6));
        if (!small()) head.addView(look.floating(R.drawable.layar_garis, Kata.t("Percakapan dan layar"), v -> startActivity(new Intent(this, DaftarActivity.class))));
        left = new View(this);
        if (!small()) head.addView(left, new LinearLayout.LayoutParams(0, 1, 1));
        who.setGravity(Gravity.CENTER_VERTICAL);
        who.setMinimumHeight(look.dp(46));
        who.setPadding(look.dp(10), 0, look.dp(17), 0);
        if (small()) who.setPadding(look.dp(2), 0, 0, 0);
        else who.setBackground(look.touch(look.glass(23), 23));
        mark = new Cahaya(look, false);
        who.addView(mark, new LinearLayout.LayoutParams(look.dp(32), look.dp(32)));
        name = look.text(AsistenAgen.NAME, 15.5f, look.text, true);
        name.setSingleLine();
        name.setMaxWidth(look.dp(156));
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        two.addView(name);
        status = look.text("", 12.5f, look.text2, false);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        two.addView(status);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
        p.leftMargin = look.dp(7);
        who.addView(two, p);
        if (!small()) {
            who.setOnClickListener(v -> startActivity(new Intent(this, TentangActivity.class)));
            who.setContentDescription(Kata.f("Tentang {0}", AsistenAgen.NAME));
        }
        p = new LinearLayout.LayoutParams(-2, -2);
        p.leftMargin = p.rightMargin = look.dp(8);
        head.addView(who, p);
        head.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        if (small()) {
            head.addView(look.button(R.drawable.asisten_maju, Kata.t("Buka penuh"), look.text2, 46, v -> whole()));
            head.addView(look.button(R.drawable.home_silang, Kata.t("Tutup"), look.text2, 46, v -> away()));
            root.addView(head, 0, new LinearLayout.LayoutParams(-1, -2));
            all.setOnClickListener(v -> away());
        } else {
            head.addView(look.floating(R.drawable.asisten_baru, Kata.t("Percakapan baru"), v -> fresh()));
            stage.addView(head, new FrameLayout.LayoutParams(-1, -2));
        }

        LinearLayout under = look.column(), line = new LinearLayout(this), box = look.column();
        pet = new Karakter(this);
        // Kotak pikselnya pas: selebar lembarnya, atau kelipatannya.
        int side = 256 * Math.max(1, Math.round(look.dp(80) / 256f));
        p = new LinearLayout.LayoutParams(side, side);
        boolean start = small() && !Kawan.right(this);
        p.gravity = start ? Gravity.START : Gravity.END;
        p.leftMargin = p.rightMargin = look.dp(18);
        pet.lean(0, start);
        if (small()) {
            pet.setOnClickListener(v -> whole());
            pet.setContentDescription(Kata.f("Buka {0}", AsistenAgen.NAME));
            pet.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
            pet.setVisibility(View.INVISIBLE);
            under.setClipChildren(false);
            stage.setClipChildren(false);
            // Hanya karakternya yang boleh lewat dari tepi, bukan isi percakapannya.
            scroll.addOnLayoutChangeListener((v, l, top, r, b, ol, ot, or, ob) -> v.setClipBounds(new android.graphics.Rect(0, 0, r - l, b - top)));
            overridePendingTransition(0, 0);
        }
        p.bottomMargin = -Math.round(side * Karakter.EMPTY) - look.dp(1);
        under.addView(pet, p);
        lit = look.column();
        under.addView(lit);
        line.setGravity(Gravity.BOTTOM);
        // Di atas aplikasi lain ada dasar gelapnya, supaya tulisan aplikasi itu tidak membayang.
        box.setBackground(small() ? new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[] {look.area(0xF0171228, 28, false), look.glass(28)}) : look.glass(28));
        line.setPadding(look.dp(5), look.dp(5), look.dp(5), look.dp(5));
        tray = new LinearLayout(this);
        tray.setPadding(look.dp(10), look.dp(10), look.dp(4), look.dp(2));
        android.widget.HorizontalScrollView slide = new android.widget.HorizontalScrollView(this);
        slide.setHorizontalScrollBarEnabled(false);
        slide.addView(tray);
        box.addView(slide);
        box.addView(line);
        tray();
        // Lembar kecilnya tertutup begitu pemilih berkas terbuka: melampirkan hanya dari layar penuh.
        if (!small()) line.addView(look.button(R.drawable.home_tambah, Kata.t("Lampirkan foto atau berkas"), look.text, 46, v -> attach()));
        microphone = look.button(R.drawable.asisten_mikrofon, Kata.t("Bicara"), look.text, 46, v -> hear());
        line.addView(microphone);
        field = new EditText(this);
        field.setHint(Kata.t(HINT));
        field.setHintTextColor(look.text2);
        field.setTextColor(look.text);
        field.setTypeface(look.face(false));
        field.setTextSize(16);
        field.setMaxLines(6);
        field.setBackground(null);
        field.setPadding(look.dp(8), look.dp(11), look.dp(6), look.dp(11));
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        field.addTextChangedListener(new android.text.TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void afterTextChanged(android.text.Editable s) {
                sending(agent != null);
            }
        });
        line.addView(field, new LinearLayout.LayoutParams(0, -2, 1));
        send = look.button(R.drawable.asisten_kirim, Kata.t("Kirim"), look.onAccent, 46, v -> {
            if (agent != null) stop();
            else ask(field.getText().toString());
        });
        line.addView(send);
        p = new LinearLayout.LayoutParams(-1, -2);
        p.setMargins(look.dp(12), 0, look.dp(12), look.dp(10));
        under.addView(box, p);
        tabs = new LinearLayout(this);
        tabs.setBackground(look.glass(31));
        tabs.setPadding(look.dp(5), look.dp(5), look.dp(5), look.dp(5));
        tab(R.drawable.asisten_kamar, Kata.t("Kamar"), null);
        tab(R.drawable.asisten_ingat, Kata.t("Ingatan"), v -> startActivity(CatatanActivity.of(this, AsistenDiri.NOTES[1])));
        tab(R.drawable.asisten_jam, Kata.t("Jadwal"), v -> TentangActivity.plans(this, null));
        tab(R.drawable.asisten_sifat, Kata.t("Dirinya"), v -> startActivity(new Intent(this, TentangActivity.class)));
        p = new LinearLayout.LayoutParams(-1, look.dp(62));
        p.setMargins(look.dp(12), 0, look.dp(12), look.dp(8));
        under.addView(tabs, p);
        bar = under;
        stage.addView(under, new FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM));
        // Isinya boleh lewat di belakang yang melayang, tetapi yang terakhir tidak tertutup.
        under.addOnLayoutChangeListener((v, l, top, r, b, ol, ot, or, ob) -> {
            if (b - top != ob - ot) v.post(this::room);
        });
        // Papan ketik memakan separuh layar: menunya mengalah.
        stage.addOnLayoutChangeListener((v, l, top, r, b, ol, ot, or, ob) -> v.post(() -> tabs.setVisibility(!small() && home && v.getHeight() > look.dp(520) ? View.VISIBLE : View.GONE)));
        sending(false);
        welcome();
        if (saved == null) take(getIntent());
        if (!small()) new Thread(() -> LampiranPilih.sweep(getApplicationContext()), "voriella-sapu-lampiran").start();
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        take(i);
    }

    private void take(Intent i) {
        if (Intent.ACTION_SEND.equals(i.getAction()) || Intent.ACTION_SEND_MULTIPLE.equals(i.getAction())) {
            shared(i);
            return;
        }
        String q = i.getStringExtra(QUESTION);
        i.removeExtra(QUESTION);
        if (q == null || q.trim().isEmpty()) return;
        field.setText(q);  // tidak langsung dikirim: aplikasi lain pun bisa membuka layar ini
        field.setSelection(field.length());
    }

    /** Yang dibagikan aplikasi lain. Hanya ditaruh di kotak tulis: pengguna yang mengirimnya. */
    private void shared(Intent i) {
        // Dibuka lagi dari daftar aplikasi terakhir: itu yang dulu, bukan yang baru.
        if ((i.getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0) return;
        java.util.List<android.net.Uri> all = new java.util.ArrayList<>();
        String words = null;
        try {
            java.util.List<?> many = Intent.ACTION_SEND_MULTIPLE.equals(i.getAction()) ? i.getParcelableArrayListExtra(Intent.EXTRA_STREAM) : null;
            if (many != null) {
                for (Object o : many) if (o instanceof android.net.Uri) all.add((android.net.Uri) o);
            } else {
                android.os.Parcelable one = i.getParcelableExtra(Intent.EXTRA_STREAM);
                if (one instanceof android.net.Uri) all.add((android.net.Uri) one);
            }
            CharSequence s = i.getCharSequenceExtra(Intent.EXTRA_TEXT);
            if (s != null) words = s.toString().trim();
        } catch (RuntimeException e) {
            Log.w("Voriella", "voriella: dibagikan", e);  // isi Intent dari aplikasi lain bisa apa saja
        }
        if (words != null && !words.isEmpty()) {
            if (words.length() > 20000) words = words.substring(0, 20000);
            String before = field.getText().toString().trim();
            field.setText(before.isEmpty() ? words : before + "\n" + words);
            field.setSelection(field.length());
        }
        if (!all.isEmpty()) bring(all);
        else if (words == null || words.isEmpty()) say(Kata.t("Tidak ada yang bisa dibaca dari yang dibagikan itu."));
    }

    @Override
    protected void onResume() {
        super.onResume();
        front = true;
        if (asked != null) AsistenJadwal.waited(this);
        if (!small()) inFront = true;
        AsistenJadwal.arm(this);
        Perbarui.arm(this);
        Renungan.arm(this);
        if (!small()) evolved();
        Tangan.tidy(this);
        if (!small()) GantiActivity.revive(this);
        // Tanpa izin ini kabar dari jadwalnya tidak terlihat; baru diminta sesudah ada jadwal.
        if (Build.VERSION.SDK_INT >= 33 && !askedToTell && (unheard || AsistenJadwal.any(this) || Renungan.every(this) > 0) && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            askedToTell = true;
            requestPermissions(new String[] {android.Manifest.permission.POST_NOTIFICATIONS}, 0);
        }
        if (small()) {
            gone = false;
            Tangan.aside = this::aside;
            enter();
            if (called != null) answer();
            return;
        }
        if (stale()) return;
        String to = next;
        next = null;
        if (to != null && to.equals(NEW)) fresh();
        else if (to != null) open(to);
        else if (home) welcome();
        shown = session;
        lit();
        told();
        if (called != null) {
            answer();
            return;
        }
        String[] tap = LayarActivity.tapped;
        if (tap == null) return;
        LayarActivity.tapped = null;
        if (agent != null) say(Kata.f("{0} masih bekerja. Ketuk lagi tombolnya sesudah selesai.", AsistenAgen.NAME));
        else ask(tap[0], tap[1]);
    }

    // ---- Sebagai lembar di atas aplikasi lain (SahutActivity) ----

    private boolean gone;  // ditutup pengguna selagi ia bekerja: hasilnya tidak memunculkan lembarnya lagi

    private boolean came, entered, leaving;

    /** Lembarnya naik, lalu karakternya masuk dari tepi yang sama dengan tempat ia mengintip. */
    private void enter() {
        if (came) return;
        came = true;
        boolean tapped = hush;
        root.setAlpha(0);
        nebula.setAlpha(0);
        nebula.hello();
        root.setTranslationY(look.dp(70));
        root.animate().alpha(1).translationY(0).setDuration(260).setInterpolator(new android.view.animation.DecelerateInterpolator(1.6f)).start();
        nebula.animate().alpha(1).setDuration(420).start();
        // Yang mengintip di tepi pergi dulu: ia hanya satu.
        main.postDelayed(() -> {
            entered = true;
            pet.setVisibility(View.VISIBLE);
            pet.setTranslationX(beyond());
            if (pet.still()) pet.once(tapped ? Karakter.HAPPY : Karakter.WAVE, 1);
            edge(0, 420, new android.view.animation.OvershootInterpolator(.9f), null);
        }, !Kawan.on(this) ? 200 : tapped ? Kawan.GREET + 230 : 420);
    }

    /** Sejauh ini ia sudah di luar layar. */
    private float beyond() {
        boolean right = Kawan.right(this);
        int w = getResources().getDisplayMetrics().widthPixels, x = root.getLeft() + pet.getLeft();
        return right ? w - x : -x - pet.getWidth();
    }

    private void edge(float to, int ms, android.animation.TimeInterpolator how, Runnable then) {
        float side = Kawan.right(this) ? -Kawan.LEAN : Kawan.LEAN, all = Math.max(1, Math.abs(beyond()));
        android.animation.ValueAnimator a = android.animation.ValueAnimator.ofFloat(pet.getTranslationX(), to);
        a.setDuration(ms);
        a.setInterpolator(how);
        a.addUpdateListener(v -> {
            float x = (float) v.getAnimatedValue();
            pet.setTranslationX(x);
            pet.lean(side * Math.min(1, Math.abs(x) / all), side > 0);
        });
        a.addListener(new android.animation.AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(android.animation.Animator x) {
                if (then != null) then.run();
            }
        });
        a.start();
    }

    /** Ia kembali ke tepinya, dan lembarnya turun. */
    private void leave() {
        if (leaving) return;
        leaving = true;
        main.removeCallbacksAndMessages(null);
        deafen();
        Panggilan.busy = false;
        root.animate().alpha(0).translationY(look.dp(70)).setStartDelay(90).setDuration(170).start();
        nebula.animate().alpha(0).setDuration(240).start();
        edge(beyond(), 230, new android.view.animation.AccelerateInterpolator(), () -> {
            finishAndRemoveTask();
            overridePendingTransition(0, 0);
        });
    }

    private void away() {
        if (agent == null) leave();
        else {
            gone = true;
            say(Kata.f("{0} tetap mengerjakannya.", AsistenAgen.NAME));
            moveTaskToBack(true);
        }
    }

    @Override
    public void onBackPressed() {
        if (small()) away();
        else super.onBackPressed();
    }

    /** Percakapan yang sama di layar penuh. */
    private void whole() {
        if (agent != null) {
            say(Kata.f("Tunggu {0} selesai dulu.", AsistenAgen.NAME));
            return;
        }
        if (!home) go(session);
        startActivity(new Intent(this, AsistenActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        finishAndRemoveTask();
    }

    /** Tangannya mau bekerja di aplikasi yang tertutup lembar ini. */
    private void aside() {
        main.post(() -> {
            if (front) moveTaskToBack(true);
        });
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (asked != null && !isFinishing() && !isChangingConfigurations()) nudge();
        // Ditinggal ke aplikasi lain: panggilan berikutnya mulai dari awal.
        if (small() && agent == null && !isFinishing()) finishAndRemoveTask();
    }

    @Override
    protected void onPause() {
        front = false;
        if (!small()) inFront = false;
        deafen();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (small()) Tangan.aside = null;
        // Layar yang satu lagi mungkin sedang bekerja.
        if (agent != null) {
            stop();
            working = false;
            Tangan.rest(null);
        }
        if (card != null) card.close();
        if (voice != null) voice.shutdown();
        super.onDestroy();
    }

    // ---- Beranda ----

    private void tab(int icon, String what, View.OnClickListener l) {
        LinearLayout t = look.column();
        int color = l == null ? look.accent : look.text2;
        t.setGravity(Gravity.CENTER);
        t.addView(look.icon(icon, color, 22));
        TextView w = look.text(what, 12, color, true);
        w.setGravity(Gravity.CENTER);
        t.addView(w);
        t.setBackground(l == null ? look.area(look.accent & 0xFFFFFF | 0x2E000000, 26, false) : look.touch(null, 26));
        t.setSelected(l == null);
        if (l != null) t.setOnClickListener(l);
        tabs.addView(t, new LinearLayout.LayoutParams(0, -1, 1));
    }

    /** Ruang di atas dan bawah isi untuk yang melayang. */
    private void room() {
        boolean low = low();
        talk.setPadding(look.dp(16), look.dp(small() ? 0 : home ? 58 : 66), look.dp(16), (bar.getVisibility() == View.GONE ? 0 : bar.getHeight()) + look.dp(10));
        if (low && !home) down();
    }

    private static boolean met;  // sudah melambai sejak aplikasinya hidup

    private void welcome() {
        home = true;
        talk.removeAllViews();
        if (small()) {
            tabs.setVisibility(View.GONE);
            top.setVisibility(View.GONE);
            nebula.talks(false);
            show("", Cahaya.CALM);
            return;
        }
        AsistenDiri self = AsistenDiri.get(this);
        boolean ready = AsistenSetelan.ready(this), first = !ready && !getSharedPreferences("voriella", 0).getBoolean("dilihat", false);
        bar.setVisibility(first ? View.GONE : View.VISIBLE);
        tabs.setVisibility(View.VISIBLE);
        int known = self.installed() ? Langkah.count(self.note(AsistenDiri.NOTES[1])) : 0;
        show(null, Cahaya.CALM);
        status.setText(self.preparing ? Kata.t("Menyiapkan ruang kerjanya") : known > 0 ? Kata.f("Ingat {0} hal", known) : "");
        status.setVisibility(status.length() == 0 ? View.GONE : View.VISIBLE);

        FrameLayout scene = new FrameLayout(this);
        scene.setClipChildren(false);
        Cahaya halo = new Cahaya(look, true);
        halo.stars(known);
        halo.state(first ? Cahaya.BORN : self.preparing ? Cahaya.WORK : Cahaya.CALM);
        scene.addView(halo, new FrameLayout.LayoutParams(-1, look.dp(330)));
        body = new Karakter(this);
        body.wear(Karakter.form(this));
        int side = 256 * Math.max(1, Math.min(getResources().getDisplayMetrics().widthPixels, look.dp(350)) / 256);
        scene.addView(body, new FrameLayout.LayoutParams(side, side, Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL));
        if (self.preparing) body.mood(Karakter.CODE);
        else if (!met) {
            met = true;
            body.once(Karakter.WAVE, 2);
        }
        space();
        talk.addView(scene, new LinearLayout.LayoutParams(-1, Math.max(look.dp(330), side + look.dp(8))));

        // Kotak bicaranya menutup tepi bawah gambarnya, seperti meja.
        LinearLayout said = look.column();
        said.setBackground(look.glass(24));
        said.setPadding(look.dp(18), look.dp(14), look.dp(18), look.dp(15));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = -Math.round(side * Karakter.EMPTY) - look.dp(12);
        talk.addView(said, p);
        String what = first ? Kata.f("Halo, aku {0}. Aku bisa mengobrol, bekerja di ruang kerjaku sendiri, dan membuat layar baru di aplikasi ini.", AsistenAgen.NAME)
                : self.preparing ? Kata.t("Ruang kerjaku sedang disiapkan. Biarkan aplikasi ini terbuka beberapa menit, ya.") : !ready ? Kata.t("Aku perlu layanan AI dulu supaya bisa berpikir.")
                : !self.installed() ? Kata.t("Aku belum punya ruang kerja. Di sana aku mengingat dan mengerjakan sesuatu.") : Kata.t("Mau mengerjakan apa?");
        TextView t = look.text(what, 17, look.text, false);
        t.setLineSpacing(0, 1.15f);
        said.addView(t);
        Runnable set = () -> TentangActivity.prepare(this, this::again);
        if (!ready || !self.installed() && !self.preparing) {
            p = new LinearLayout.LayoutParams(-1, -2);
            p.topMargin = look.dp(14);
            said.addView(look.pill(ready ? Kata.t("Siapkan ruang kerjanya") : Kata.t("Pilih layanan AI"), true, ready ? v -> set.run() : v -> startActivity(TentangActivity.brain(this))), p);
        }
        if (first) {
            p = new LinearLayout.LayoutParams(-1, -2);
            p.topMargin = look.dp(8);
            said.addView(look.pill(Kata.t("Lihat-lihat dulu"), false, v -> {
                getSharedPreferences("voriella", 0).edit().putBoolean("dilihat", true).apply();
                welcome();
            }), p);
        }
        if (ready) {
            LinearLayout row = new LinearLayout(this);
            row.setPadding(look.dp(16), 0, look.dp(16), 0);
            for (Object[] o : new Object[][] {{R.drawable.asisten_hp, look.gold, Kata.t("Keadaan HP"), Kata.t("Bagaimana keadaan HP-ku sekarang?")}, {R.drawable.asisten_air, look.green, Kata.t("Pencatat minum"), Kata.t("Buatkan layar pencatat minum air")},
                    {R.drawable.asisten_kotak, look.blue, Kata.t("Halaman web kecil"), Kata.t("Jalankan halaman web kecil di Docker, lalu buka di HP")}})
                if (self.installed() || (Integer) o[0] == R.drawable.asisten_hp) offer(row, (Integer) o[0], (Integer) o[1], (String) o[2], (String) o[3]);
            android.widget.HorizontalScrollView side2 = new android.widget.HorizontalScrollView(this);
            side2.setHorizontalScrollBarEnabled(false);
            side2.addView(row);
            p = new LinearLayout.LayoutParams(-1, -2);
            p.topMargin = look.dp(10);
            p.leftMargin = p.rightMargin = -look.dp(16);
            talk.addView(side2, p);
        }
        room();
    }

    private void again() {
        if (home) welcome();
    }

    private void space() {
        talk.addView(new View(this), new LinearLayout.LayoutParams(-1, 0, 1));
    }

    private void offer(LinearLayout row, int icon, int color, String what, String ask) {
        LinearLayout r = new LinearLayout(this);
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(look.dp(48));
        r.setPadding(look.dp(8), 0, look.dp(15), 0);
        r.setBackground(look.touch(look.area(look.card, 24, true), 24));
        r.addView(look.chip(icon, color));
        TextView t = look.text(what, 14.5f, look.text, false);
        t.setPadding(look.dp(9), 0, 0, 0);
        r.addView(t);
        r.setContentDescription(ask);
        r.setOnClickListener(v -> ask(ask));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
        if (row.getChildCount() > 0) p.leftMargin = look.dp(8);
        row.addView(r, p);
    }

    /** Keluar dari kamarnya: percakapannya dimulai. */
    private void begin() {
        if (!home) return;
        home = false;
        body = null;
        talk.removeAllViews();
        bar.setVisibility(View.VISIBLE);
        tabs.setVisibility(View.GONE);
        if (small()) {
            top.setVisibility(View.VISIBLE);
            nebula.talks(true);
        }
        show("", Cahaya.CALM);
        room();
    }

    /** Keadaannya di kepala layar, dan pada dirinya. s null: di kamarnya. */
    private void show(String s, int light) {
        boolean room = s == null;
        mark.setVisibility(room ? View.GONE : View.VISIBLE);
        mark.state(light);
        left.setVisibility(room ? View.VISIBLE : View.GONE);
        status.setText(room ? "" : Kata.t(s));
        status.setVisibility(room || s.isEmpty() ? View.GONE : View.VISIBLE);
        pet.setVisibility(room ? View.GONE : small() && !entered ? View.INVISIBLE : View.VISIBLE);
        if (nebula != null) nebula.busy(light == Cahaya.WORK);
        if (room) name.setText(AsistenAgen.NAME);
        // Yang sudah dibunuh tinggal rohnya, sampai diajak bicara lagi.
        pet.wear(light == Cahaya.WRONG && dying ? Karakter.SPIRIT : Karakter.form(this));
        if (light == Cahaya.DONE) pet.once(Karakter.HAPPY, 3);
        else pet.mood(light == Cahaya.WORK ? s.equals("Sedang bekerja") ? Karakter.CODE : Karakter.THINK : light == Cahaya.ASK ? Karakter.WAVE : light == Cahaya.WRONG ? dying ? Karakter.SLEEP : Karakter.SAD : Karakter.IDLE);
    }

    /** Yang dikabarkannya selagi pengguna tidak ada. */
    private void told() {
        JSONArray a = AsistenJadwal.told(this);
        if (a.length() == 0) return;
        begin();
        for (int i = 0; i < a.length(); i++) {
            note(AsistenJadwal.time(a.optJSONObject(i).optLong("kapan")));
            speech(a.optJSONObject(i).optString("isi"));
        }
        getSystemService(android.app.NotificationManager.class).cancel("voriella", 1);
    }

    /** Halaman di ruangnya yang masih terbuka di HP: selalu terlihat, dan bisa ditutup dari sini. */
    private void lit() {
        lit.removeAllViews();
        AsistenDiri self = AsistenDiri.get(this);
        if (!self.on()) return;
        for (int port : self.ports.all()) {
            LinearLayout l = new LinearLayout(this);
            l.setGravity(Gravity.CENTER_VERTICAL);
            l.setPadding(look.dp(17), 0, look.dp(8), 0);
            l.setBackground(look.glass(24));
            View dot = new View(this);
            dot.setBackground(look.area(look.light, 4, false));
            l.addView(dot, new LinearLayout.LayoutParams(look.dp(8), look.dp(8)));
            TextView t = look.text(Kata.f("localhost:{0} terbuka di HP ini", port), 14, look.text2, false);
            t.setPadding(look.dp(10), 0, 0, 0);
            t.setMinHeight(look.dp(48));
            t.setGravity(Gravity.CENTER_VERTICAL);
            t.setOnClickListener(v -> browse("http://localhost:" + port));
            l.addView(t, new LinearLayout.LayoutParams(0, -2, 1));
            l.addView(look.action(0, Kata.t("Tutup"), look.accent, v -> later(() -> self.ports.close(port), Kata.t("Halamannya ditutup."), this::lit)));
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
            p.setMargins(look.dp(12), 0, look.dp(12), look.dp(8));
            lit.addView(l, p);
        }
    }

    // ---- Percakapan ----

    private void fresh() {
        if (agent != null) {
            say(Kata.t("Hentikan dulu yang sedang dikerjakannya."));
            return;
        }
        history = new JSONArray();
        items = new JSONArray();
        session = "layar-" + System.currentTimeMillis();
        local = false;
        answer = null;
        steps = null;
        welcome();
        scroll.scrollTo(0, 0);
    }

    private void open(String which) {
        if (agent != null) {
            say(Kata.t("Hentikan dulu yang sedang dikerjakannya."));
            return;
        }
        JSONObject o = new Riwayat(getFilesDir()).read(which);
        if (o == null) {
            say(Kata.t("Percakapan itu tidak bisa dibuka."));
            return;
        }
        fresh();
        begin();
        session = which;
        local = o.optBoolean("lokal");
        items = o.optJSONArray("isi");
        for (int i = 0; i < items.length(); i++) {
            JSONObject x = items.optJSONObject(i);
            switch (x.optString("j")) {
                case "kamu":
                    mine(x.optString("isi"), x.optJSONArray("lampiran"));
                    break;
                case "dia":
                    speech(x.optString("isi"));
                    break;
                case "langkah":
                    try {
                        add(new KartuLangkah(look, x), 8);
                    } catch (JSONException ignored) {
                        // kartu yang rusak tidak menghalangi yang lain
                    }
                    break;
                case "kirim":
                    given(x);
                    break;
                default:
                    note(x.optString("isi"));
            }
        }
        String to = seek;
        seek = null;
        if (to == null || !show(to)) down();
    }

    private boolean show(String words) {
        String[] want = Riwayat.plain(words).split("\\s+");
        View best = null;
        int most = 0;
        for (int i = 0; i < talk.getChildCount(); i++) {
            if (!(talk.getChildAt(i) instanceof TextView)) continue;
            String s = Riwayat.plain(((TextView) talk.getChildAt(i)).getText().toString());
            int n = 0;
            for (String w : want) if (s.contains(w)) n++;
            if (n <= most) continue;
            most = n;
            best = talk.getChildAt(i);
        }
        if (best == null) return false;
        View to = best;
        scroll.postDelayed(() -> scroll.scrollTo(0, Math.max(0, to.getTop() - look.dp(80))), 120);
        return true;
    }

    /** Yang tampil, supaya bisa dibuka lagi. */
    private JSONObject keep(String kind, String what) {
        try {
            JSONObject o = new JSONObject().put("j", kind).put("isi", what);
            items.put(o);
            return o;
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    private void save() {
        try {
            if (said != null) said.put("isi", raw.toString());
            new Riwayat(getFilesDir()).save(session, items, local);
        } catch (IOException | JSONException e) {
            Log.w("Voriella", "voriella: riwayat", e);
        }
    }

    private void add(View v, int above) {
        LinearLayout.LayoutParams p = v.getLayoutParams() instanceof LinearLayout.LayoutParams ? (LinearLayout.LayoutParams) v.getLayoutParams() : new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = look.dp(above);
        boolean low = low();
        talk.addView(v, p);
        if (low && !home) down();
    }

    private boolean low() {
        return talk.getHeight() - scroll.getScrollY() - scroll.getHeight() < look.dp(80);
    }

    private void down() {
        scroll.post(() -> scroll.scrollTo(0, talk.getHeight()));
    }

    private void mine(String s, JSONArray with) {
        for (int i = 0; with != null && i < with.length(); i++) {
            JSONObject o = with.optJSONObject(i);
            if (o == null) continue;
            File f = new Riwayat(getFilesDir()).picture(o.optString("gambar"));
            android.graphics.Bitmap b = f == null ? null : android.graphics.BitmapFactory.decodeFile(f.getPath());
            View v;
            LinearLayout.LayoutParams p;
            if (b == null) {
                v = paper(o.optString("nama"), o.optString("besar"));
                p = new LinearLayout.LayoutParams(-2, -2);
            } else {
                v = photo(b, o.optString("nama"));
                p = (LinearLayout.LayoutParams) v.getLayoutParams();
            }
            p.gravity = Gravity.END;
            v.setLayoutParams(p);
            add(v, i == 0 ? 20 : 6);
            if (s.isEmpty() && !small() && name.getText().toString().equals(AsistenAgen.NAME)) name.setText(o.optString("nama"));
        }
        if (s.isEmpty()) return;
        TextView me = look.text(s, 16, look.text, false);
        me.setTextIsSelectable(true);
        me.setBackground(look.area(look.bubble, 20, false));
        me.setPadding(look.dp(15), look.dp(10), look.dp(15), look.dp(10));
        if (!small() && name.getText().toString().equals(AsistenAgen.NAME)) name.setText(s);
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-2, -2);
        p.gravity = Gravity.END;
        p.leftMargin = look.dp(56);
        me.setLayoutParams(p);
        add(me, with == null || with.length() == 0 ? 20 : 6);
    }

    private TextView speech(String s) {
        TextView t = look.text("", 16.5f, look.text, false);
        t.setText(look.styled(s));
        t.setTextIsSelectable(true);
        t.setLineSpacing(0, 1.2f);
        add(t, 14);
        return t;
    }

    private void note(String s) {
        add(look.text(s, 14, look.text2, false), 14);
    }

    private View photo(android.graphics.Bitmap b, String what) {
        ImageView g = new ImageView(this);
        g.setImageBitmap(b);
        g.setScaleType(ImageView.ScaleType.CENTER_CROP);
        round(g, 20);
        g.setContentDescription(what);
        float k = Math.min(look.dp(230) / (float) b.getWidth(), look.dp(260) / (float) b.getHeight());
        g.setLayoutParams(new LinearLayout.LayoutParams(Math.max(look.dp(64), Math.round(b.getWidth() * k)), Math.max(look.dp(64), Math.round(b.getHeight() * k))));
        return g;
    }

    // ---- Berkas pemberiannya ----

    /** Yang baru diberikannya, dipindahkan ke percakapan ini. */
    private void gives() {
        for (Lampiran l; (l = AsistenBerkas.made.poll()) != null; ) try {
            Riwayat r = new Riwayat(getFilesDir());
            JSONObject o = keep("kirim", l.name).put("berkas", r.file(session, l.file)).put("jenis", l.type).put("besar", Lampiran.size(l.size));
            if (l.small != null) o.put("gambar", r.picture(session, l.small));
            given(o);
        } catch (IOException | JSONException e) {
            Log.w("Voriella", "voriella: pemberian", e);
            say(Kata.f("{0} tidak bisa ditampilkan. Periksa sisa penyimpanan HP.", l.name));
        }
    }

    private void given(JSONObject o) {
        File f = new Riwayat(getFilesDir()).picture(o.optString("gambar"));
        android.graphics.Bitmap b = f == null ? null : android.graphics.BitmapFactory.decodeFile(f.getPath());
        if (b != null) {
            View v = photo(b, o.optString("isi"));
            v.setOnClickListener(w -> offer(o));
            add(v, 14);
        }
        result(b == null ? R.drawable.asisten_berkas : R.drawable.asisten_gambar, o.optString("isi"), Kata.f("{0}. Ketuk untuk menyimpan atau membuka", o.optString("besar")), v -> offer(o));
    }

    private void offer(JSONObject o) {
        String name = o.optString("isi"), type = o.optString("jenis");
        File f = new Riwayat(getFilesDir()).file(o.optString("berkas"));
        if (f == null || !f.isFile()) {
            say(Kata.t("Berkas itu sudah tidak ada."));
            return;
        }
        android.net.Uri u = BerkasKirim.of(f.getName(), name);
        boolean picture = type.startsWith("image/");
        sheet(name).choice(Kata.t("Simpan ke HP"), picture ? Kata.t("Ke Galeri, album Voriella") : Kata.t("Ke folder Download/Voriella"),
                        () -> later(() -> BerkasKirim.save(getApplicationContext(), f, name, type), picture ? Kata.t("Tersimpan di Galeri, album Voriella.") : Kata.t("Tersimpan di folder Download/Voriella."), null))
                .choice(Kata.t("Buka"), Kata.t("Di aplikasi lain"), () -> hand(new Intent(Intent.ACTION_VIEW).setDataAndType(u, type), u))
                .choice(Kata.t("Bagikan"), Kata.t("Kirim lewat aplikasi lain"), () -> hand(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType(type).putExtra(Intent.EXTRA_STREAM, u).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null), u)).show();
    }

    private void hand(Intent i, android.net.Uri u) {
        i.setClipData(android.content.ClipData.newRawUri(null, u));
        try {
            startActivity(i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
        } catch (android.content.ActivityNotFoundException e) {
            say(Kata.t("Tidak ada aplikasi di HP ini yang bisa membukanya. Simpan atau bagikan saja."));
        }
    }

    // ---- Lampiran ----

    private static final int PICK = 31;

    private void attach() {
        if (with.size() + reading >= Lampiran.MOST) {
            say(Kata.f("Paling banyak {0} lampiran di satu pesan.", Lampiran.MOST));
            return;
        }
        HomeLook.keyboard(field, false);
        sheet(Kata.t("Lampirkan")).choice(Kata.t("Foto"), Kata.f("{0} melihat gambarnya", AsistenAgen.NAME), () -> pick(new Intent(Intent.ACTION_GET_CONTENT).setType("image/*")))
                .choice(Kata.t("Berkas"), Kata.t("PDF, dokumen, tabel, arsip, atau apa saja"), () -> pick(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*"))).show();
    }

    private void pick(Intent i) {
        try {
            startActivityForResult(i.addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true), PICK);
        } catch (android.content.ActivityNotFoundException e) {
            say(Kata.t("Tidak ada aplikasi pemilih berkas di HP ini."));
        }
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != PICK || result != RESULT_OK || data == null) return;
        java.util.List<android.net.Uri> all = new java.util.ArrayList<>();
        android.content.ClipData c = data.getClipData();
        for (int i = 0; c != null && i < c.getItemCount(); i++) if (c.getItemAt(i).getUri() != null) all.add(c.getItemAt(i).getUri());
        if (all.isEmpty() && data.getData() != null) all.add(data.getData());
        bring(all);
    }

    /** Disalin di belakang layar ke kotak tulisnya. */
    private void bring(java.util.List<android.net.Uri> all) {
        int free = Math.max(0, Lampiran.MOST - with.size() - reading);
        if (all.size() > free) {
            say(Kata.f("Paling banyak {0} lampiran di satu pesan.", Lampiran.MOST));
            all = all.subList(0, free);
        }
        if (all.isEmpty()) return;
        java.util.List<android.net.Uri> these = all;
        reading += these.size();
        tray();
        new Thread(() -> {
            for (android.net.Uri u : these) {
                Lampiran got = null;
                String wrong = null;
                try {
                    got = LampiranPilih.read(this, u);
                } catch (IOException | RuntimeException e) {
                    Log.w("Voriella", "voriella: lampiran", e);
                    wrong = e instanceof IOException && e.getMessage() != null ? e.getMessage() : Kata.t("Berkas itu tidak bisa dibuka.");
                }
                Lampiran l = got;
                String w = wrong;
                main.post(() -> {
                    reading--;
                    if (l != null) with.add(l);
                    if (w != null) say(w);
                    tray();
                });
            }
        }, "voriella-lampiran").start();
    }

    /** Yang menunggu dikirim, di atas kotak tulisnya. Masing-masing bisa dilepas. */
    private void tray() {
        tray.removeAllViews();
        ((View) tray.getParent()).setVisibility(with.isEmpty() && reading == 0 ? View.GONE : View.VISIBLE);
        for (Lampiran l : with) {
            FrameLayout one = new FrameLayout(this);
            if (l.small == null) one.addView(paper(l.name, Lampiran.size(l.size)), new FrameLayout.LayoutParams(-2, look.dp(64)));
            else {
                ImageView g = new ImageView(this);
                g.setImageBitmap(android.graphics.BitmapFactory.decodeByteArray(l.small, 0, l.small.length));
                g.setScaleType(ImageView.ScaleType.CENTER_CROP);
                round(g, 14);
                g.setContentDescription(l.name);
                one.addView(g, new FrameLayout.LayoutParams(look.dp(64), look.dp(64)));
            }
            // Yang diketuk selebar jempol, yang terlihat kecil di sudutnya.
            FrameLayout x = new FrameLayout(this);
            ImageView cross = look.icon(R.drawable.home_silang, look.text, 22);
            cross.setPadding(look.dp(4), look.dp(4), look.dp(4), look.dp(4));
            cross.setBackground(look.area(0xD9171228, 11, false));
            FrameLayout.LayoutParams p = new FrameLayout.LayoutParams(look.dp(22), look.dp(22), Gravity.TOP | Gravity.END);
            p.setMargins(0, look.dp(4), look.dp(4), 0);
            x.addView(cross, p);
            x.setContentDescription(Kata.f("Lepas {0}", l.name));
            x.setOnClickListener(v -> {
                with.remove(l);
                l.file.delete();
                tray();
            });
            one.addView(x, new FrameLayout.LayoutParams(look.dp(44), look.dp(44), Gravity.TOP | Gravity.END));
            LinearLayout.LayoutParams q = new LinearLayout.LayoutParams(-2, look.dp(64));
            q.rightMargin = look.dp(8);
            tray.addView(one, q);
        }
        if (reading > 0) {
            TextView t = look.text(Kata.t("Menyiapkan…"), 14, look.text2, false);
            t.setGravity(Gravity.CENTER_VERTICAL);
            t.setPadding(look.dp(8), 0, look.dp(12), 0);
            tray.addView(t, new LinearLayout.LayoutParams(-2, look.dp(64)));
        }
        if (send != null) sending(agent != null);
    }

    /** Berkas yang bukan gambar: nama dan besarnya. */
    private View paper(String what, String size) {
        LinearLayout r = new LinearLayout(this), two = look.column();
        r.setGravity(Gravity.CENTER_VERTICAL);
        r.setMinimumHeight(look.dp(64));
        r.setPadding(look.dp(12), look.dp(8), look.dp(34), look.dp(8));
        r.setBackground(look.area(look.bubble, 14, false));
        r.addView(look.chip(R.drawable.asisten_berkas, look.accent));
        TextView t = look.text(what, 14.5f, look.text, true);
        t.setMaxLines(1);
        t.setMaxWidth(look.dp(170));
        t.setEllipsize(android.text.TextUtils.TruncateAt.MIDDLE);
        two.addView(t);
        two.addView(look.text(size, 12.5f, look.text2, false));
        two.setPadding(look.dp(10), 0, 0, 0);
        r.addView(two);
        return r;
    }

    private void round(View v, float radius) {
        v.setClipToOutline(true);
        v.setOutlineProvider(new android.view.ViewOutlineProvider() {
            @Override
            public void getOutline(View w, android.graphics.Outline o) {
                o.setRoundRect(0, 0, w.getWidth(), w.getHeight(), look.dp(radius));
            }
        });
    }

    /** Dengan yang sudah dilampirkan. */
    private void ask(String s) {
        if (reading > 0) {
            say(Kata.t("Lampirannya masih disiapkan."));
            return;
        }
        ask(s, s.trim(), new java.util.ArrayList<>(with));
    }

    private void ask(String s, String sent) {
        ask(s, sent, new java.util.ArrayList<>());
    }

    /** sent: yang sampai ke model, bila lebih lengkap dari yang ditampilkan. */
    private void ask(String s, String sent, java.util.List<Lampiran> bring) {
        String q = s.trim();
        if (q.isEmpty() && bring.isEmpty() || agent != null) return;
        if (working) {
            say(Kata.f("{0} masih bekerja.", AsistenAgen.NAME));
            return;
        }
        AsistenOtak brain;
        try {
            if (!AsistenSetelan.ready(this)) {
                startActivity(TentangActivity.brain(this));
                return;
            }
            brain = AsistenSetelan.gemma(this) ? null : AsistenSetelan.brain(this);
        } catch (GeneralSecurityException | IOException e) {
            say(Kata.t("Kunci API tidak bisa dibaca lagi. Isi ulang."));
            startActivity(TentangActivity.brain(this));
            return;
        }
        AsistenDiri self = AsistenDiri.get(this);
        // Yang dimulai di mesin cadangan diselesaikan di sana: riwayatnya hanya ada di situ.
        boolean inside = self.installed() && history.length() == 0;
        if (brain == null && !bring.isEmpty()) {
            say(Kata.t("Gemma belum bisa membuka lampiran. Ganti layanan AI untuk pesan ini."));
            return;
        }
        for (Lampiran l : bring) if (!inside && l.picture == null) {
            say(self.installed() ? Kata.t("Berkas tidak bisa dibuka di percakapan ini. Mulai percakapan baru, lalu lampirkan lagi.") : Kata.f("Untuk membuka berkas, {0} perlu ruang kerjanya. Siapkan dulu dari berandanya.", AsistenAgen.NAME));
            return;
        }
        deafen();
        aloud = spoken;
        spoken = false;
        if (q.equals(field.getText().toString().trim())) field.setText("");
        HomeLook.keyboard(field, false);
        begin();
        JSONArray kept = new JSONArray();
        for (Lampiran l : bring) try {
            JSONObject o = new JSONObject().put("nama", l.name).put("besar", Lampiran.size(l.size));
            if (l.small != null) o.put("gambar", new Riwayat(getFilesDir()).picture(session, l.small));
            kept.put(o);
        } catch (IOException | JSONException e) {
            Log.w("Voriella", "voriella: lampiran", e);
        }
        if (with.removeAll(bring)) tray();
        JSONArray before = brain == null ? copy(items) : null;
        mine(q, kept);
        local |= brain == null;
        JSONObject me = keep("kamu", q);
        try {
            if (kept.length() > 0) me.put("lampiran", kept);
        } catch (JSONException ignored) {
        }
        save();
        down();
        answer = null;
        said = null;
        steps = null;
        dying = false;
        last = new String[] {q, sent};
        lastWith = bring;
        show("Sedang berpikir", Cahaya.WORK);
        AsistenPercakapan[] mine = new AsistenPercakapan[1];
        AsistenAgen.Layar screen = new AsistenAgen.Layar() {
            private void show(Runnable r) {
                main.post(() -> {
                    if (agent == mine[0]) r.run();
                });
            }

            @Override
            public void text(String more) {
                show(() -> write(more));
            }

            @Override
            public void step(String what, String outcome) {
                step(what, null, outcome);
            }

            @Override
            public void step(String what, String detail, String outcome) {
                show(() -> did(what, detail, outcome));
            }

            @Override
            public boolean allow(String what) throws InterruptedException {
                return allow(what, "Izinkan");
            }

            @Override
            public boolean allow(String what, String verb) throws InterruptedException {
                // Selagi tangannya bekerja, yang terlihat pengguna adalah aplikasi lain.
                if (!front && Tangan.on()) return Tangan.ask(what, verb);
                SynchronousQueue<Boolean> q = new SynchronousQueue<>();
                show(() -> question(what, verb, q));
                return q.take();
            }
        };
        List<AsistenAgen.Alat> tools = brain == null ? AsistenAlat.few(this, () -> front) : AsistenAlat.all(this, () -> front);
        // Model lain belum tentu bisa melihat gambar, dan sebagian menolak seluruh permintaannya.
        if (brain != null && !brain.claude && !brain.chatgpt) {
            tools.removeIf(t -> Tangan.sees(t));
            for (AsistenAgen.Alat t : tools) t.blind = true;
        }
        AsistenPercakapan now = mine[0] = agent = brain == null ? new AsistenGemma(this, tools, before, session, screen) : inside
                ? self.new Bicara(this, brain, tools, session, false, history, screen)
                : new AsistenAgen(brain, tools, history, screen);
        now.bring(bring);
        working = true;
        Tangan.work(this::stop);
        sending(true);
        String time = new SimpleDateFormat("EEEE, d MMMM yyyy HH.mm", new Locale("id")).format(new Date());
        Thread t = new Thread(() -> {
            String wrong;
            try (Terjaga busy = new Terjaga()) {
                wrong = now.ask(sent.isEmpty() ? "(Tanpa tulisan, hanya lampiran.)" : sent, time, AsistenDiri.get(this).notes());
            }
            main.post(() -> {
                if (agent == now) end(wrong);
            });
        }, "asisten");
        worker = t;
        t.start();
    }

    private static JSONArray copy(JSONArray a) {
        JSONArray b = new JSONArray();
        for (int i = 0; i < a.length(); i++) b.put(a.opt(i));
        return b;
    }

    private Thread worker;
    private String[] last;
    private java.util.List<Lampiran> lastWith;
    private String session = "layar-" + System.currentTimeMillis();
    private StringBuilder raw = new StringBuilder();  // jawaban yang sedang ditulis, sebelum dirapikan

    private void sending(boolean busy) {
        boolean on = busy || field.getText().toString().trim().length() > 0 || !with.isEmpty();
        send.setImageResource(busy ? R.drawable.asisten_henti : R.drawable.asisten_kirim);
        send.setColorFilter(on ? look.onAccent : look.text2);
        send.setBackground(look.touch(look.area(on ? look.accent : look.high, 23, false), 23));
        send.setContentDescription(busy ? Kata.t("Hentikan") : Kata.t("Kirim"));
        microphone.setVisibility(busy ? View.GONE : View.VISIBLE);
        field.setHint(busy ? Kata.t("Tulis pesan berikutnya") : Kata.t(HINT));
    }

    private void did(String what, String detail, String outcome) {
        boolean starts = outcome == null;
        show(what.equals(AsistenPi.WAIT) && starts ? "Layanan AI macet, mencoba lagi" : what.equals(AsistenDiri.WAKE) && starts ? "Menyalakan ruang kerjanya" : starts ? "Sedang bekerja" : "Sedang berpikir", Cahaya.WORK);
        if (what.equals(AsistenPi.LAST)) dying = "selesai".equals(outcome);
        if (what.equals(AsistenPi.WAIT) || what.equals(AsistenDiri.WAKE) || what.equals(AsistenPi.LAST)) return;
        try {
            if (steps == null) {
                steps = new KartuLangkah(look, new JSONObject());
                items.put(steps.saved);
                add(steps, 14);
            } else if (starts && answer != null) {
                // Kartunya tetap satu, dan selalu di bawah yang sudah dikatakannya.
                talk.removeView(steps);
                for (int i = 0; i < items.length(); i++) if (items.opt(i) == steps.saved) items.remove(i);
                items.put(steps.saved);
                add(steps, 14);
            }
            if (starts) quietly();
            boolean low = low();
            steps.step(what, detail, outcome);
            if (low) down();
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Jawaban yang sedang ditulis selesai; yang berikutnya paragraf baru. */
    private void quietly() {
        try {
            if (said != null) said.put("isi", raw.toString());
        } catch (JSONException ignored) {
        }
        said = null;
        answer = null;
    }

    private void write(String more) {
        if (answer == null) {
            if (more.trim().isEmpty()) return;
            raw = new StringBuilder();
            said = keep("dia", "");
            answer = speech("");
        }
        boolean low = low();
        raw.append(more);
        answer.setText(look.styled(raw.toString()));
        if (low) down();
    }

    private void question(String what, String verb, SynchronousQueue<Boolean> q) {
        waiting = q;
        show("Menunggu kamu", Cahaya.ASK);
        int cut = what.indexOf("\n\n");
        card = sheet(cut < 0 ? what : what.substring(0, cut)).must(() -> reply(false)).quiet(verb.equals("Izinkan") ? Kata.t("Jangan") : Kata.f("Jangan {0}", Kata.t(verb).toLowerCase(Kata.locale())), () -> reply(false)).main(Kata.t(verb), () -> reply(true));
        if (cut >= 0) card.text(what.substring(cut + 2));
        if (verb.equals("Bunuh")) pet.mood(Karakter.ANGRY);
        card.show();
        asked = cut < 0 ? what : what.substring(0, cut);
        if (!front) nudge();
    }

    /** Kartunya tidak terlihat: dikabari, supaya tidak terasa macet. Isinya hanya judul kartu itu. */
    private void nudge() {
        if (!AsistenJadwal.waits(this, asked, new Intent(this, getClass()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))) unheard = true;
    }

    private void reply(boolean yes) {
        if (asked != null) AsistenJadwal.waited(this);
        asked = null;
        SynchronousQueue<Boolean> q = waiting;
        waiting = null;
        if (card != null) card.close();
        card = null;
        if (q == null) return;
        show("Sedang bekerja", Cahaya.WORK);
        // Yang menunggu mungkin baru akan mulai menunggu.
        new Thread(() -> {
            try {
                q.offer(yes, 5, java.util.concurrent.TimeUnit.SECONDS);
            } catch (InterruptedException ignored) {
            }
        }, "asisten-jawab").start();
    }

    private void stop() {
        if (agent == null) return;
        agent.stop();
        reply(false);
        if (worker != null) worker.interrupt();
        // Riwayat dipegang thread itu sampai selesai: yang baru dimulai sesudahnya.
        show("Menghentikan", Cahaya.WORK);
    }

    private void end(String wrong) {
        agent = null;
        worker = null;
        working = false;
        Panggilan.look();
        Tangan.rest(front || gone ? null : getClass());
        sending(false);
        try {
            if (steps != null) steps.rest();
        } catch (JSONException ignored) {
        }
        String spoke = answer == null ? "" : answer.getText().toString();
        quietly();
        if (wrong == null) show(dying ? "Tiada" : "", dying ? Cahaya.WRONG : Cahaya.DONE);
        else if (wrong.equals("Dihentikan.")) {
            show("", Cahaya.CALM);
            note(Kata.t("Kamu menghentikannya."));
            keep("catatan", Kata.t("Kamu menghentikannya."));
        } else trouble(wrong);
        if (wrong == null && aloud && !spoke.isEmpty()) speak(spoke);
        aloud = false;
        gone = false;
        gives();
        gifts();
        widgets();
        lit();
        save();
        down();
        if (!small() && !stale()) planted();
    }

    /** Hasil evolusi yang baru ditanam: langsung bisa dipakai. */
    private void planted() {
        int id = Evolusi.fresh;
        Pohon.Titik t = id == 0 || !front ? null : new Pohon(getFilesDir()).get(id);
        if (t == null) return;
        Evolusi.fresh = 0;
        sheet(Kata.f("Pakai {0} sekarang?", t.name)).text(t.wish + "\n\n" + Kata.t("Aplikasinya dibuka ulang sebentar, dan container yang berjalan ikut berhenti. Percakapan ini tetap ada. Kamu bisa berganti kapan saja di Dirinya, Pohon evolusi."))
                .quiet(Kata.t("Nanti"), null).main(Kata.t("Pakai"), () -> PohonActivity.use(this, id)).show();
    }

    /** Sesudah menyala: kabar bila yang dipilih gagal, dan gambar Kamar untuk pohonnya. */
    private void evolved() {
        planted();
        Pohon tree = new Pohon(getFilesDir());
        String bad = tree.failed();
        if (bad != null) sheet(Kata.t("Kembali ke yang asli")).text(Kata.f("“{0}” dua kali berhenti sendiri saat dibuka, jadi sekarang yang dipakai {1} yang asli. Ingatan dan percakapannya tetap ada. Minta {1} memperbaikinya, atau pilih titik lain di pohon evolusi.", bad, AsistenAgen.NAME)).main(Kata.t("Tutup"), null).show();
        else if (agent == null && Renungan.unseen(this)) PohonActivity.proposal(this, null);
        int id = tree.active();
        Pohon.Titik t = tree.get(id);
        java.io.File f = tree.picture(id);
        if (tree.all().isEmpty() || tree.stale() || f.lastModified() > (t == null ? 0 : t.changed)) return;
        root.postDelayed(() -> {
            if (!front || !home || !hasWindowFocus() || all.getWidth() == 0 || field.length() > 0) return;
            float s = 330f / all.getWidth();
            android.graphics.Bitmap b = android.graphics.Bitmap.createBitmap(330, Math.round(all.getHeight() * s), android.graphics.Bitmap.Config.ARGB_8888);
            android.graphics.Canvas c = new android.graphics.Canvas(b);
            c.scale(s, s);
            try {
                all.draw(c);
            } catch (RuntimeException e) {
                return;  // tanpa gambar saja
            }
            new Thread(() -> {
                try (java.io.FileOutputStream o = new java.io.FileOutputStream(f)) {
                    b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 84, o);
                } catch (IOException e) {
                    f.delete();
                }
            }, "voriella-gambar").start();
        }, 2500);
    }

    /** Bahasanya berganti: seluruh layarnya dibuat lagi, dengan percakapan yang sama. */
    private boolean stale() {
        if (made.equals(Kata.code()) || agent != null) return false;
        if (next == null && !home) next = session;
        recreate();
        return true;
    }

    /** Apa yang terjadi, dan selalu ada langkah berikutnya. */
    private void trouble(String wrong) {
        show("Terhenti", Cahaya.WRONG);
        boolean on = wrong.contains("“lanjutkan”") || wrong.contains("“" + Kata.t("lanjutkan") + "”");
        wrong = Kata.t(wrong);
        speech(wrong);
        keep("dia", wrong);
        String[] again = last;
        java.util.List<Lampiran> bring = lastWith;
        LinearLayout two = new LinearLayout(this);
        two.addView(look.pill(Kata.t("Ganti layanan"), false, v -> startActivity(TentangActivity.brain(this))), new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(0, -2, 1);
        p.leftMargin = look.dp(10);
        two.addView(look.pill(on ? Kata.t("Teruskan") : Kata.t("Coba lagi"), true, v -> {
            if (agent != null) return;
            talk.removeView(two);
            if (on) ask(Kata.t("lanjutkan"), Kata.t("lanjutkan"));
            else ask(again[0], again[1], bring);
        }), p);
        add(two, 14);
    }

    /** Yang baru dibuatnya, sebagai langkah berikutnya. */
    private void gifts() {
        for (Integer n; (n = AsistenPort.opened.poll()) != null; ) {
            String at = "http://localhost:" + n;
            result(R.drawable.asisten_web, Kata.t("Buka halaman web"), Kata.f("Di peramban, localhost:{0}", n), v -> browse(at));
        }
        for (String n; (n = AsistenLayar.made.poll()) != null; ) try {
            JSONObject p = new LayarBerkas(getFilesDir()).read(n);
            if (p != null) result(R.drawable.layar_daftar, Kata.f("Buka {0}", p.optString("judul")), Kata.f("Layar buatan {0}", AsistenAgen.NAME), v -> startActivity(LayarActivity.of(this, p.optString("nama"))));
        } catch (IOException | JSONException ignored) {
        }
    }

    private void widgets() {
        for (String n; (n = AsistenIsiDaya.made.poll()) != null; ) {
            JSONObject d = AsistenIsiDaya.read(this, n);
            String name = n;
            if (d != null) result(R.drawable.asisten_daya, Kata.f("Putar {0}", d.optString("judul")), n.equals(IsiDayaActivity.picked(this)) ? Kata.t("Muncul saat charger dicolok") : Kata.t("Animasi isi daya, belum dipakai"), v -> IsiDayaActivity.sample(this, name));
        }
        for (String n; (n = AsistenWidget.made.poll()) != null; ) try {
            JSONObject d = Widget.files(this).read(n);
            if (d != null) result(R.drawable.layar_daftar, Kata.f("Lihat {0}", d.optString("judul")), Widget.placed(this, n) == 0 ? Kata.f("Widget buatan {0}, belum dipasang", AsistenAgen.NAME) : Kata.t("Widget di layar utama"), v -> startActivity(WidgetActivity.of(this, d.optString("nama"))));
        } catch (IOException | JSONException ignored) {
        }
    }

    private void result(int icon, String what, String more, View.OnClickListener l) {
        LinearLayout b = look.box();
        b.addView(look.row(icon, look.accent, what, more, look.icon(R.drawable.asisten_maju, look.text2, 20), l));
        add(b, 14);
    }

    // ---- Suara: mendengar dengan TinyASR (AsistenTelinga), bicara dengan mesin suara HP ----

    private AsistenTelinga ear;

    private volatile boolean talks;  // sahutannya belum selesai diucapkan
    private boolean hands;  // dipanggil: ucapannya langsung dikirim

    private void answer() {
        String s = called;
        called = null;
        boolean quiet = hush;
        hush = false;
        if (working) {
            Panggilan.busy = false;
            if (agent != null && s.isEmpty()) return;  // cukup diperlihatkan
            say(Kata.f("{0} masih bekerja.", AsistenAgen.NAME));
            return;
        }
        if (!s.isEmpty()) {
            spoken = true;
            ask(s);
            Panggilan.busy = false;
            return;
        }
        // Mikrofon baru dibuka sesudah sahutannya selesai, supaya ia tidak mendengar dirinya sendiri.
        hands = true;
        Runnable go = () -> {
            if (!hands || !front) Panggilan.busy = false;
            else if (ear == null) hear();
        };
        if (quiet) {
            go.run();
            return;
        }
        talks = true;
        speak(Kata.t("Ya?"));
        main.postDelayed(new Runnable() {
            int waited;

            @Override
            public void run() {
                waited += 100;
                if (waited < 500 || talks && waited < 4000) main.postDelayed(this, 100);
                else go.run();
            }
        }, 100);
    }

    /** Sekali mulai, sekali lagi selesai; ia juga berhenti sendiri sesudah hening. */
    private void hear() {
        if (agent != null) return;
        if (ear != null) {
            ear.finish();
            return;
        }
        if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[] {android.Manifest.permission.RECORD_AUDIO}, HEAR);
            return;
        }
        try {
            String[] model = Bahasa.ear(this);
            if (model == null && !Bahasa.heard(this)) {
                say(Kata.t("Bahasa ini belum bisa didengar di HP. Ketik saja, ya."));
                hands = false;
                Panggilan.busy = false;
                return;
            }
            if (model != null && !AsistenTelinga.have(this, model)) {
                hands = false;
                Panggilan.busy = false;
                fetch(model);
                return;
            }
        } catch (IOException e) {
            say(Kata.t("Model suara tidak bisa dibuka. Periksa sisa penyimpanan HP."));
            return;
        }
        if (voice != null) voice.stop();
        Panggilan.busy = true;
        HomeLook.keyboard(field, false);
        field.setHint(Kata.t("Mendengarkan…"));
        microphone.setContentDescription(Kata.t("Selesai bicara"));
        if (nebula != null) nebula.hears(true);
        ear = new AsistenTelinga(this, new AsistenTelinga.Listener() {
            @Override
            public void loud(float level) {
                if (nebula != null) nebula.loud(level);
                microphone.setBackground(look.touch(look.area((int) (40 + 160 * level) << 24 | look.accent & 0xFFFFFF, 23, false), 23));
            }

            @Override
            public void writing() {
                quiet();
                field.setHint(Kata.t("Menuliskan…"));
            }

            @Override
            public void done(String text, String wrong) {
                ear = null;
                Panggilan.busy = false;
                boolean now = hands;
                hands = false;
                quiet();
                if (wrong != null) say(wrong);
                if (text == null) return;
                if (now && agent == null) {
                    spoken = true;
                    ask(text);
                    return;
                }
                // Tidak langsung dikirim: yang salah dengar bisa dibetulkan dulu.
                String before = field.getText().toString().trim();
                field.setText(before.isEmpty() ? text : before + " " + text);
                field.setSelection(field.length());
                spoken = true;
            }
        });
    }

    private boolean fetching;

    /** Pendengaran tiap bahasa diunduh saat pertama kali dipakai; Indonesia sudah ada di APK. */
    private void fetch(String[] model) {
        if (fetching) {
            say(Kata.t("Pendengarannya masih diunduh."));
            return;
        }
        sheet(Kata.f("Unduh pendengaran {0}?", Kata.locale().getDisplayLanguage(Kata.locale()))).text(Kata.f("Sekali saja, {0} MB. Sesudah itu ucapanmu ditulis di HP ini, tanpa internet.", Long.parseLong(model[2]) >> 20))
                .quiet(Kata.t("Nanti"), null).main(Kata.t("Unduh"), () -> {
                    fetching = true;
                    say(Kata.t("Mengunduh…"));
                    later(() -> {
                        try {
                            AsistenTelinga.fetch(this, model);
                        } finally {
                            fetching = false;
                        }
                    }, Kata.t("Pendengarannya siap. Ketuk mikrofon untuk bicara."), null);
                }).show();
    }

    private void quiet() {
        if (nebula != null) nebula.hears(false);
        field.setHint(Kata.t(HINT));
        microphone.setContentDescription(Kata.t("Bicara"));
        microphone.setBackground(look.touch(null, 23));
    }

    private void deafen() {
        hands = false;
        if (ear == null) return;
        Panggilan.busy = false;
        ear.cancel();
        ear = null;
        quiet();
    }

    @Override
    public void onRequestPermissionsResult(int request, String[] what, int[] given) {
        super.onRequestPermissionsResult(request, what, given);
        if (request == AsistenLokasi.ASK) AsistenLokasi.answered();
        if (request != HEAR) return;
        if (given.length > 0 && given[0] == android.content.pm.PackageManager.PERMISSION_GRANTED) hear();
        else say(Kata.f("Tanpa izin mikrofon, {0} tidak bisa mendengar.", AsistenAgen.NAME));
    }

    private void speak(String s) {
        if (voice != null) {
            voice.speak(s, TextToSpeech.QUEUE_FLUSH, null, "asisten");
            return;
        }
        voice = new TextToSpeech(this, ok -> {
            if (ok != TextToSpeech.SUCCESS || voice == null) {
                talks = false;
                return;
            }
            if (voice.setLanguage(Kata.locale()) < TextToSpeech.LANG_AVAILABLE) {
                say(Kata.t("Mesin suara HP ini belum punya bahasa itu. Tambahkan di setelan HP, bagian teks ke ucapan."));
                talks = false;
                return;
            }
            voice.setOnUtteranceProgressListener(new android.speech.tts.UtteranceProgressListener() {
                @Override
                public void onStart(String id) {
                }

                @Override
                public void onDone(String id) {
                    talks = false;
                }

                @Override
                public void onError(String id) {
                    talks = false;
                }
            });
            voice.speak(s, TextToSpeech.QUEUE_FLUSH, null, "asisten");
        });
    }
}
