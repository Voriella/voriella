package id.voriella.voriella;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.GeneralSecurityException;
import java.util.List;
import java.util.Map;

/** Ingatannya, ruang kerjanya, kebiasaannya, dan layanan yang dipakainya untuk berpikir. */
public final class TentangActivity extends Dasar {
    private static final String BRAIN = "otak", UPDATE = "perbarui", HOME = Perbarui.REPO;
    private LinearLayout box;
    private LinearLayout body;
    private Boolean programs;  // null: belum diketahui

    /** Langsung ke pilihan layanan AI. */
    static Intent brain(Context c) {
        return new Intent(c, TentangActivity.class).putExtra(BRAIN, true);
    }

    /** Langsung memeriksa versi baru. */
    static Intent update(Context c) {
        return new Intent(c, TentangActivity.class).putExtra(UPDATE, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        head(Kata.f("Tentang {0}", AsistenAgen.NAME), null, null);
        body = look.column();
        body.setPadding(look.dp(16), 0, look.dp(16), look.dp(24));
        ScrollView s = new ScrollView(this);
        s.addView(body);
        root.addView(s, new LinearLayout.LayoutParams(-1, 0, 1));
        if (saved == null && getIntent().getBooleanExtra(BRAIN, false)) service();
        if (saved == null && getIntent().getBooleanExtra(UPDATE, false)) update();
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        if (i.getBooleanExtra(UPDATE, false)) update();
    }

    @Override
    protected void onResume() {
        super.onResume();
        draw();
        check();
        Rilis r = waiting;
        if (r == null || !Perbarui.allowed(this)) return;
        waiting = null;
        if (!busy()) bring(r);
    }

    private long used = -1;

    static String gb(long bytes) {
        return bytes < 100L << 20 ? (bytes >> 20) + " MB" : String.format(Kata.locale(), "%.1f GB", bytes / 1073741824.0);
    }

    private void size() {
        AsistenDiri self = AsistenDiri.get(this);
        int now = self.most();
        Lembar l = sheet(Kata.t("Ukuran ruang kerjanya")).text(Kata.f("Terpakai {0}. HP ini masih punya {1} kosong. Ruangnya tidak memesan tempat: yang dipakai hanya sebesar isinya. Bila batasnya tercapai, pekerjaannya dihentikan sebelum memenuhi HP-mu.", (used < 0 ? "…" : gb(used)), gb(getFilesDir().getUsableSpace())));
        for (int n : AsistenDiri.SIZES) l.choice(n == 0 ? Kata.t("Tanpa batas") : n + " GB", n == now ? Kata.t("Sedang dipakai") : null, () -> {
            self.most(n);
            draw();
        });
        l.show();
    }

    private void check() {
        later(() -> used = AsistenDiri.get(this).measure(), null, this::draw);
        boolean[] on = new boolean[1];
        later(() -> on[0] = AsistenDiri.get(this).containers(), null, () -> {
            programs = on[0];
            draw();
        });
    }

    private View next() {
        return look.icon(R.drawable.asisten_maju, look.text2, 20);
    }

    private TextView word(String s) {
        return look.text(s, 15, look.accent, true);
    }

    private void put(View v) {
        box.addView(v);
    }

    /** Kelompok baru; name null: tanpa judul. */
    private void group(String name) {
        if (name != null) body.addView(look.group(name));
        box = look.box();
        body.addView(box);
    }

    private void draw() {
        AsistenDiri self = AsistenDiri.get(this);
        body.removeAllViews();
        boolean there = self.installed();

        group(Kata.t("Dirinya"));
        boolean spirit = Karakter.form(this).equals(Karakter.SPIRIT);
        put(look.row(R.drawable.asisten_rupa, look.accent, Kata.t("Wujudnya"), spirit ? Kata.t("Roh") : Kata.t("Manusia"), word(Kata.t("Ganti")), v -> {
            Karakter.form(this, spirit ? Karakter.HUMAN : Karakter.SPIRIT);
            draw();
        }));
        int known = there ? Langkah.count(self.note(AsistenDiri.NOTES[1])) : 0;
        put(look.row(R.drawable.asisten_ingat, look.gold, Kata.t("Yang ia ingat"), known == 0 ? Kata.t("Belum ada") : Kata.f("{0} hal", known), next(), v -> startActivity(CatatanActivity.of(this, AsistenDiri.NOTES[1]))));
        put(look.row(R.drawable.asisten_sifat, look.rose, Kata.t("Sifat dan kebiasaannya"), Kata.t("Ditulisnya sendiri"), next(), v -> startActivity(CatatanActivity.of(this, AsistenDiri.NOTES[0]))));

        group(Kata.t("Ruang kerja"));
        if (self.preparing) put(look.row(R.drawable.asisten_daya, look.gold, Kata.t("Sedang disiapkan"), Kata.t("Biarkan aplikasi ini terbuka beberapa menit"), null, null));
        else if (!there) put(look.row(R.drawable.asisten_daya, look.text2, Kata.t("Belum disiapkan"), Kata.t("Di sana ia mengingat dan mengerjakan sesuatu"), word(Kata.t("Siapkan")), v -> prepare(this, this::draw)));
        else if (!self.on()) put(look.row(R.drawable.asisten_daya, look.text2, Kata.t("Padam"), Kata.t("Menyala sendiri saat dipakai"), null, null));
        else put(look.row(R.drawable.asisten_daya, look.green, Kata.t("Menyala"), programs == null ? Kata.t("Memeriksa") : programs ? Kata.t("Ada program yang berjalan") : Kata.t("Padam sendiri sesudah 2 menit"), word(Kata.t("Padamkan")), v -> {
            if (!busy()) later(self::rest, Kata.t("Ruang kerjanya padam. Ia menyala lagi saat dipakai."), this::check);
        }));
        for (int port : self.ports.all())
            put(look.row(R.drawable.asisten_web, look.accent, Kata.t("Halaman web terbuka"), Kata.f("localhost:{0}, hanya di HP ini", port), word(Kata.t("Tutup")), v -> later(() -> self.ports.close(port), Kata.t("Halamannya ditutup."), this::draw)));
        if (there) {
            int most = self.most();
            put(look.row(R.drawable.asisten_ruang, look.gold, Kata.t("Ukuran ruangnya"), (used < 0 ? Kata.t("Menghitung") : Kata.f("Terpakai {0}", gb(used))) + (most == 0 ? Kata.t(", tanpa batas") : Kata.f(" dari batas {0} GB", most)), word(Kata.t("Atur")), v -> size()));
        }
        boolean net = self.internet();
        put(look.lead(look.toggle("Internet", Kata.t("Untuk mengunduh dan mencari"), net, v -> later(() -> self.internet(!net), null, this::draw)), R.drawable.asisten_web, look.blue));

        boolean hands = Tangan.on();
        put(look.lead(look.toggle(Kata.t("Kendalikan HP"), hands ? Kata.t("Menyala, mati sendiri sesudah dipakai") : Kata.t("Membaca dan mengetuk aplikasi lain"), hands, v -> {
            if (hands) {
                Tangan.close(this);
                body.postDelayed(this::draw, 300);
            } else hands();
        }), R.drawable.asisten_hp, look.rose));

        boolean mine = Panggilan.chosen(this), hears = mine && Panggilan.on(this), always = Panggilan.always(this);
        put(look.lead(look.toggle(Kata.t("Menyahut saat dipanggil"), !mine ? Kata.t("Perlu menjadi asisten bawaan HP") : hears ? Kata.f("Katakan “Hei {0}”", AsistenAgen.NAME) : Kata.t("Mendengarkan namanya"), hears, v -> {
            if (!mine) sheet(Kata.t("Jadikan asisten bawaan?")).text(Kata.f("Di halaman berikutnya ketuk Aplikasi asisten digital, lalu pilih {0}.", AsistenAgen.NAME)).quiet(Kata.t("Batal"), null).main(Kata.t("Buka setelan"), () -> Panggilan.settings(this)).show();
            else if (hears) {
                Panggilan.set(this, false, always);
                draw();
            } else if (checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED) requestPermissions(new String[] {android.Manifest.permission.RECORD_AUDIO}, 1);
            else sheet(Kata.t("Dengarkan namanya?")).text(Kata.f("Mikrofon menyala selama layar menyala atau HP diisi daya, dan titik hijau tampak terus. Suara di sekitar ditulis di HP ini untuk mencari “{0}”, lalu langsung dibuang. Yang kamu katakan sesudah dipanggil dikirim ke layanan AI.\n\nBaterai lebih cepat habis, dan orang lain juga bisa memanggilnya.", AsistenAgen.NAME)).quiet(Kata.t("Jangan"), null).main(Kata.t("Dengarkan"), () -> {
                Panggilan.set(this, true, always);
                draw();
            }).show();
        }), R.drawable.asisten_mikrofon, look.green));
        if (hears) put(look.lead(look.toggle(Kata.t("Juga saat layar mati"), Kata.t("Baterai lebih boros"), always, v -> {
            Panggilan.set(this, true, !always);
            draw();
        }), R.drawable.asisten_daya, look.gold));

        boolean seen = mine && Kawan.on(this) && Kawan.allowed(this);
        put(look.lead(look.toggle(Kata.t("Tampil di atas aplikasi lain"), !mine ? Kata.t("Perlu menjadi asisten bawaan HP") : Kata.t("Ketuk untuk memanggil, geser ke mana saja"), seen, v -> {
            if (!mine) Panggilan.settings(this);
            else if (seen) {
                Kawan.set(this, false);
                draw();
            } else if (Kawan.allowed(this)) {
                Kawan.set(this, true);
                draw();
            } else sheet(Kata.f("Tampilkan {0} di layar?", AsistenAgen.NAME)).text(Kata.f("Karakternya muncul di atas aplikasi lain. Android meminta izinmu sekali: di halaman berikutnya nyalakan izin untuk {0}.\n\nSebagian aplikasi bank menolak ketukan selama ada yang tampil di atasnya. Sembunyikan dengan menggesernya ke bawah layar.", AsistenAgen.NAME))
                    .quiet(Kata.t("Batal"), null).main(Kata.t("Buka setelan"), () -> {
                        Kawan.set(this, true);
                        Kawan.ask(this);
                    }).show();
        }), R.drawable.asisten_rupa, look.accent));

        boolean charge = mine && IsiDayaActivity.on(this), lock = IsiDayaActivity.locked(this);
        put(look.lead(look.toggle(Kata.t("Animasi isi daya"), !mine ? Kata.t("Perlu menjadi asisten bawaan HP") : Kata.t("Muncul sebentar saat charger dicolok"), charge, v -> {
            if (!mine) Panggilan.settings(this);
            else {
                IsiDayaActivity.set(this, !charge, lock);
                draw();
            }
        }), R.drawable.asisten_daya, look.gold));
        JSONObject own = AsistenIsiDaya.chosen(this);
        if (charge) put(look.row(R.drawable.asisten_ubah, look.rose, Kata.t("Pilihan animasinya"), own == null ? AsistenAgen.NAME : own.optString("judul"), next(), v -> charges()));
        if (charge) put(look.lead(look.toggle(Kata.t("Juga di layar kunci"), Kata.t("Menutup animasi bawaan HP, termasuk pilihan mode isi dayanya"), lock, v -> {
            IsiDayaActivity.set(this, true, !lock);
            draw();
        }), R.drawable.asisten_hp, look.text2));

        group(Kata.t("Kebiasaan"));
        put(look.row(R.drawable.asisten_otak, look.accent, Kata.t("Layanan AI"), AsistenSetelan.ready(this) ? (AsistenSetelan.chatgpt(this) ? "ChatGPT, " : "") + AsistenSetelan.model(this) : Kata.t("Belum dipilih"), next(), v -> service()));
        String tongue = Bahasa.chosen(this);
        put(look.row(R.drawable.asisten_bahasa, look.green, Kata.t("Bahasa"), tongue.equals(Bahasa.PHONE) ? Kata.f("Mengikuti HP: {0}", Bahasa.all(this).get(Kata.code())) : Bahasa.all(this).get(Kata.code()), next(), v -> tongue()));
        boolean wakes = AsistenJadwal.on(this);
        put(look.lead(look.toggle(Kata.t("Bangun sendiri"), Kata.t("Mengerjakan jadwalnya saat aplikasi ditutup"), wakes, v -> {
            AsistenJadwal.allow(this, !wakes);
            draw();
        }), R.drawable.asisten_jam, look.gold));
        int plans = AsistenJadwal.count(this);
        put(look.row(R.drawable.asisten_jam, look.gold, Kata.t("Jadwalnya"), plans == 0 ? Kata.t("Belum ada") : Kata.f("{0} jadwal", plans), next(), v -> plans(this, this::draw)));

        group(Kata.t("Lanjutan"));
        put(look.row(R.drawable.asisten_kotak, look.blue, "Docker", Kata.t("Container dan image di ruang kerjanya"), next(), v -> startActivity(new Intent(this, DockerActivity.class))));
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            Pohon.Titik t = new Pohon(getFilesDir()).get(new Pohon(getFilesDir()).active());
            put(look.row(R.drawable.asisten_mekar, look.accent, Kata.t("Pohon evolusi"), t == null ? Kata.f("{0} mengubah kode aplikasinya sendiri", AsistenAgen.NAME) : Kata.f("Memakai {0}", t.name), next(), v -> startActivity(new Intent(this, PohonActivity.class))));
            put(look.row(R.drawable.asisten_ubah, look.rose, Kata.t("Evolusi otomatis"), PohonActivity.automatic(this), next(), v -> PohonActivity.settings(this, this::draw)));
        }
        boolean watched = self.watched();
        put(look.lead(look.toggle(Kata.t("Pantauan dari komputer"), Kata.t("Lewat adb"), watched, v -> {
            if (watched) later(() -> self.watched(false), null, this::draw);
            else sheet(Kata.t("Izinkan pantauan dari komputer?")).text(Kata.t("Komputer yang sudah kamu izinkan untuk debugging HP ini bisa masuk ke ruang kerjanya: membaca ingatan dan percakapan, dan menjalankan perintah di sana. Aplikasi lain di HP tidak bisa, dan kunci API tidak ada di sana.")).quiet(Kata.t("Jangan"), null).main(Kata.t("Izinkan"), () -> later(() -> self.watched(true), null, this::draw)).show();
        }), R.drawable.asisten_komputer, look.blue));

        group(Kata.t("Tentang aplikasi"));
        boolean official = Perbarui.mine(this), renews = Perbarui.on(this);
        put(look.row(R.drawable.asisten_kotak, look.accent, Kata.t("Versi"), Perbarui.version(this), official ? word(Kata.t("Periksa")) : next(), v -> {
            if (official) update();
            else browse(HOME + "/releases");
        }));
        if (official) put(look.lead(look.toggle(Kata.t("Perbarui sendiri"), Kata.t("Dari GitHub, lewat Wi-Fi, saat tidak dipakai"), renews, v -> {
            Perbarui.set(this, !renews);
            draw();
            if (!renews && !Perbarui.allowed(this)) permit();
        }), R.drawable.asisten_daya, look.green));
        put(look.row(R.drawable.asisten_web, look.blue, Kata.t("Kode sumber"), HOME.substring(8), next(), v -> browse(HOME)));
        put(look.row(R.drawable.asisten_dukung, look.rose, Kata.f("Dukung {0}", AsistenAgen.NAME), Kata.t("Lewat GitHub Sponsors"), next(), v -> browse("https://github.com/sponsors/Voriella")));
        put(look.row(R.drawable.layar_daftar, look.gold, Kata.t("Lisensi"), Kata.t("GPL v3, dan karya pihak lain"), next(), v -> startActivity(new Intent(this, LisensiActivity.class))));

        group(null);
        ((LinearLayout.LayoutParams) box.getLayoutParams()).topMargin = look.dp(22);
        LinearLayout forget = look.row(Kata.t("Hapus ingatan dan ruang kerja"), null, null, v -> forget());
        ((TextView) ((LinearLayout) forget.getChildAt(0)).getChildAt(0)).setTextColor(look.danger);
        put(forget);
    }

    // ---- Versi baru ----

    private boolean looking;
    private Rilis waiting;  // dipasang begitu izinnya diberikan

    private void update() {
        if (looking) return;
        looking = true;
        say(Kata.t("Memeriksa versi baru…"));
        Rilis[] r = new Rilis[1];
        boolean[] asked = new boolean[1];
        later(() -> {
            r[0] = Perbarui.find(this);
            asked[0] = true;
        }, null, () -> {
            looking = false;
            if (!asked[0]) return;
            if (r[0] == null) say(Kata.t("Sudah versi terbaru."));
            else offer(r[0]);
        });
    }

    private void offer(Rilis r) {
        String more = r.notes.length() > 1500 ? r.notes.substring(0, 1500) + "…" : r.notes;
        sheet(Kata.f("Versi {0} sudah ada", r.version)).text(more.replace("**", "").replace("`", "").replace("\r", "")).text(Kata.f("Unduhannya {0}. Aplikasinya tertutup sebentar saat dipasang, dan container yang berjalan ikut berhenti. Ingatan dan percakapannya tetap ada.", gb(r.size)))
                .quiet(Kata.t("Nanti"), null).main(Kata.t("Perbarui"), () -> {
                    if (!Perbarui.allowed(this)) {
                        waiting = r;
                        permit();
                    } else if (!busy()) bring(r);
                }).show();
    }

    private void bring(Rilis r) {
        TextView t = look.text(Kata.f("Mengunduh {0}%", 0), 15.5f, look.text2, false);
        Lembar l = sheet(Kata.f("Versi {0}", r.version)).view(t, 8).show();
        later(() -> Perbarui.install(this, Perbarui.fetch(this, r, n -> runOnUiThread(() -> t.setText(n < 100 ? Kata.f("Mengunduh {0}%", n) : Kata.t("Memasang…"))))), null, () -> body.postDelayed(l::close, 2500));
    }

    /** Android meminta izin ini sekali untuk tiap aplikasi yang memasang APK. */
    private void permit() {
        sheet(Kata.t("Izinkan memasang pembaruan?")).text(Kata.f("Di halaman berikutnya nyalakan izin untuk {0}, lalu kembali ke sini. Yang dipasangnya dari GitHub hanya {0} sendiri, dan Android menolak berkas yang bukan dari pembuat yang sama.", AsistenAgen.NAME))
                .quiet(Kata.t("Batal"), null).main(Kata.t("Buka setelan"), () -> startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, android.net.Uri.parse("package:" + getPackageName())))).show();
    }

    private void tongue() {
        if (busy()) return;
        String now = Bahasa.chosen(this);
        Lembar l = sheet(Kata.t("Bahasa")).text(Kata.f("Untuk tampilan, pendengaran, dan suaranya. {0} sendiri menjawab dalam bahasa yang kamu pakai.", AsistenAgen.NAME));
        l.choice(Kata.t("Ikuti HP"), now.equals(Bahasa.PHONE) ? Kata.t("Sedang dipakai") : null, () -> speak(Bahasa.PHONE));
        for (Map.Entry<String, String> b : Bahasa.all(this).entrySet()) l.choice(b.getValue(), b.getKey().equals(now) ? Kata.t("Sedang dipakai") : null, () -> speak(b.getKey()));
        l.choice(Kata.t("Minta bahasa lain"), Kata.f("{0} menerjemahkannya sendiri, bisa beberapa menit", AsistenAgen.NAME), () -> {
            AsistenActivity.go(null);
            startActivity(AsistenActivity.of(this, Kata.t("Tambahkan bahasa ")));
        });
        l.show();
    }

    private void charges() {
        String now = AsistenIsiDaya.chosen(this) == null ? AsistenIsiDaya.USUAL : IsiDayaActivity.picked(this);
        Lembar l = sheet(Kata.t("Animasi isi daya")).text(Kata.t("Ketuk untuk memakai dan melihat contohnya."));
        l.choice(AsistenAgen.NAME, now.equals(AsistenIsiDaya.USUAL) ? Kata.t("Sedang dipakai") : Kata.t("Bawaan"), () -> charge(AsistenIsiDaya.USUAL));
        for (JSONObject d : AsistenIsiDaya.files(this).all()) l.choice(d.optString("judul"), d.optString("nama").equals(now) ? Kata.t("Sedang dipakai") : null, () -> charge(d.optString("nama")));
        l.choice(Kata.t("Minta yang baru"), Kata.t("Ceritakan yang kamu mau"), () -> {
            AsistenActivity.go(null);
            startActivity(AsistenActivity.of(this, Kata.t("Buatkan animasi isi daya ")));
        });
        l.show();
    }

    private void charge(String name) {
        IsiDayaActivity.pick(this, name);
        IsiDayaActivity.sample(this, name);
        draw();
    }

    private void speak(String code) {
        Bahasa.choose(this, code);
        later(() -> Widget.all(this, null), null, null);
        recreate();
    }

    private void hands() {
        sheet(Kata.t("Kendalikan HP")).text(Kata.f("{0} bisa membaca layar, mengetuk, dan mengetik di aplikasi lain untuk mengerjakan permintaanmu. Isi dan gambar layarnya dikirim ke layanan AI yang kamu pakai.\n\nAplikasi bank, dompet digital, sandi, dan setelan tidak disentuh. Mengirim, membeli, dan menghapus selalu bertanya dulu. Selama bekerja ada tombol berhenti kecil di tepi layar, bisa digeser.\n\nAndroid meminta kamu menyalakannya sendiri: di halaman berikutnya ketuk {1}, lalu geser tombolnya. Mati sendiri 2 menit sesudah tugas selesai, atau 10 menit bila tidak dipakai.", AsistenAgen.NAME, AsistenAgen.NAME))
                .quiet(Kata.t("Batal"), null).main(Kata.t("Buka setelan"), () -> Tangan.open(this)).show();
    }

    private void forget() {
        if (busy()) return;
        boolean[] evolved = new boolean[1];
        sheet(Kata.t("Hapus ingatan dan ruang kerja?")).text(Kata.f("{0} akan lupa semuanya: catatan, percakapan, alat dan layar buatannya beserta isinya, jadwal, pohon evolusi, dan cadangannya. Ini tidak bisa dibatalkan. Berkas dan aplikasi lain tidak tersentuh.", AsistenAgen.NAME)).quiet(Kata.t("Jangan hapus"), null).main(Kata.t("Hapus semua"), () -> later(() -> {
            AsistenDiri.get(this).forget();
            AsistenJadwal.clear(this);
            Renungan.clear(this);
            new LayarBerkas(getFilesDir()).clear();
            AsistenIsiDaya.files(this).clear();
            new Riwayat(getFilesDir()).clear();
            AsistenActivity.go(null);
            Pohon p = new Pohon(getFilesDir());
            evolved[0] = p.active() != 0;
            p.clear();
        }, Kata.t("Sudah dihapus."), () -> {
            if (evolved[0]) GantiActivity.go(this);
            else draw();
        })).show();
    }

    static void plans(Dasar a, Runnable then) {
        int n = AsistenJadwal.count(a);
        Lembar l = a.sheet(Kata.t("Jadwalnya")).text(n == 0 ? Kata.t("Belum ada. Minta saja di percakapan, misalnya untuk memeriksa sesuatu besok pagi.") : AsistenJadwal.list(a));
        if (n > 0) l.quiet(Kata.t("Hapus semua"), () -> {
            AsistenJadwal.clear(a);
            if (then != null) then.run();
        });
        l.main(Kata.t("Tutup"), null).show();
    }

    static void prepare(Dasar a, Runnable then) {
        a.sheet(Kata.t("Siapkan ruang kerjanya?")).text(Kata.t(AsistenDiri.ASKS).substring(Kata.t(AsistenDiri.ASKS).indexOf('?') + 2)).quiet(Kata.t("Nanti"), null).main(Kata.t("Siapkan"), () -> {
            AsistenDiri self = AsistenDiri.get(a);
            self.preparing = true;
            a.later(self::prepare, Kata.t("Ruang kerjanya siap."), then);
            then.run();
        }).show();
    }

    private static EditText entry(Dasar a, Lembar l, String name, String value, int type) {
        HomeLook look = a.look;
        View label = look.text(name, 14, look.text2, false);
        l.view(label, 14);
        EditText e = new EditText(a);
        e.setTag(label);
        e.setTextColor(look.text);
        e.setHintTextColor(look.text2);
        e.setTypeface(look.face(false));
        e.setTextSize(16);
        e.setInputType(InputType.TYPE_CLASS_TEXT | type);
        e.setText(value);
        e.setBackground(look.area(look.empty, 12, true));
        e.setPadding(look.dp(14), look.dp(13), look.dp(14), look.dp(13));
        e.setContentDescription(name);
        l.view(e, 6);
        return e;
    }

    // ---- Layanan AI ----

    private static AsistenChatgpt.Masuk entering;

    private void service() {
        if (busy()) return;
        if (AsistenSetelan.gemma(this)) gemma();
        else if (AsistenSetelan.chatgpt(this) || !AsistenSetelan.keyed(this)) plan(null);  // yang baru: tanpa kunci API dulu
        else keyed();
    }

    /** Gemma di HP ini. */
    private void gemma() {
        Lembar l = sheet("Gemma");
        int got = AsistenGemma.fetched(this);
        if (got >= 0) {
            l.text(Kata.f("Sedang diunduh: {0}%. Unduhannya lanjut di latar selama ada Wi-Fi.", got)).choice(Kata.t("Batalkan unduhan"), null, () -> AsistenGemma.cancel(this)).quiet(Kata.t("Tutup"), null)
                    .main(Kata.t("Lihat lagi"), this::gemma).show();
            return;
        }
        String about = Kata.f("AI kecil dari Google yang berjalan di HP ini sendiri. Gratis, bisa tanpa internet, dan yang kamu tulis tidak dikirim ke mana pun.\n\nIa bisa mengobrol, membuka aplikasi, memasang alarm, timer, dan pengingat, mencatat, serta berhitung. Untuk widget, layar, Docker, lampiran, mengendalikan HP, dan jadwal bangun, {0} perlu layanan di internet.", AsistenAgen.NAME);
        if (!AsistenGemma.have(this)) {
            boolean fits = AsistenGemma.fits(this);
            l.text(about + "\n\n" + (fits ? Kata.t("Modelnya diunduh sekali, 2,5 GB, lewat Wi-Fi.") : Kata.t("Memori HP ini terlalu kecil untuk Gemma. Ia perlu HP dengan RAM 6 GB ke atas."))).choice(Kata.t("Pakai layanan lain"), null, this::keyed).quiet(Kata.t("Batal"), null);
            if (fits) l.main(Kata.t("Unduh"), () -> later(() -> AsistenGemma.fetch(this), Kata.t("Mengunduh Gemma. Kemajuannya ada di notifikasi."), null));
            l.show();
            return;
        }
        boolean on = AsistenSetelan.gemma(this);
        l.text(about + "\n\n" + Kata.t("Jawaban pertama perlu sekitar setengah menit, karena modelnya dibuka dulu."))
                .choice(Kata.t("Pakai layanan lain"), null, this::keyed).choice(Kata.t("Hapus modelnya"), Kata.t("Mengosongkan 2,5 GB"), () -> {
                    AsistenGemma.delete(this);
                    AsistenSetelan.gemma(this, false);
                    draw();
                }).quiet(Kata.t("Tutup"), null);
        if (!on) l.main(Kata.t("Pakai Gemma"), () -> {
            AsistenSetelan.gemma(this, true);
            AsistenJadwal.arm(this);
            AsistenActivity.go(null);
            if (getIntent().getBooleanExtra(BRAIN, false)) finish();
            else draw();
        });
        l.show();
    }

    /** Langganan ChatGPT. all: daftar modelnya bila sudah diambil. */
    private void plan(Map<String, String> all) {
        AsistenChatgpt p = AsistenSetelan.plan(this);
        if (!p.in()) {
            sheet("ChatGPT").text(Kata.f("Pakai langganan ChatGPT-mu (Go, Plus, Pro, atau Business), tanpa kunci API. Yang kamu tulis dan hasil pekerjaan {0} dikirim ke OpenAI, dan pemakaiannya dihitung ke jatah langgananmu. Masuknya di peramban; {1} tidak melihat sandimu.", AsistenAgen.NAME, AsistenAgen.NAME))
                    .choice(Kata.t("Pakai layanan lain"), Kata.t("Gemma di HP, Claude, atau server sendiri"), this::keyed).quiet(Kata.t("Batal"), null).main(Kata.t("Lanjutkan dengan ChatGPT"), this::enter).show();
            return;
        }
        if (all == null) {
            Map<String, String>[] got = new Map[1];
            later(() -> got[0] = p.models(), null, () -> {
                if (got[0] != null) plan(got[0]);
                else if (!p.in()) plan(null);
                else out(p, sheet("ChatGPT").text(Kata.t("Daftar modelnya belum bisa diambil.")));
            });
            return;
        }
        String now = AsistenSetelan.chatgpt(this) ? AsistenSetelan.model(this) : "", who = p.email();
        Lembar l = sheet("ChatGPT").text(Kata.f("{0} Pilih modelnya.", (who.isEmpty() ? Kata.t("Sudah masuk.") : Kata.f("Masuk sebagai {0}.", who))));
        for (Map.Entry<String, String> m : all.entrySet()) l.choice(m.getValue(), m.getKey().equals(now) ? Kata.t("Sedang dipakai") : null, () -> use(m.getKey()));
        out(p, l);
    }

    private void out(AsistenChatgpt p, Lembar l) {
        l.choice(Kata.t("Lihat pemakaian"), Kata.t("Sisa jatah langgananmu, di situs ChatGPT"), () -> browse(AsistenChatgpt.USAGE)).choice(Kata.t("Pakai layanan lain"), Kata.t("Gemma di HP, Claude, atau server sendiri"), this::keyed)
                .choice(Kata.t("Keluar dari ChatGPT"), null, () -> {
                    String[] told = new String[1];
                    later(() -> told[0] = p.leave(), null, () -> {
                        AsistenSetelan.noChatgpt(this);
                        AsistenActivity.go(null);
                        say(told[0] == null ? Kata.t("Sudah keluar.") : told[0]);
                        draw();
                    });
                }).main(Kata.t("Tutup"), null).show();
    }

    private void use(String model) {
        if (busy()) return;
        boolean changed = AsistenSetelan.gemma(this) || !AsistenSetelan.chatgpt(this) || !model.equals(AsistenSetelan.model(this));
        AsistenSetelan.chatgpt(this, model);
        AsistenJadwal.arm(this);
        if (changed) AsistenActivity.go(null);
        if (getIntent().getBooleanExtra(BRAIN, false)) finish();
        else draw();
    }

    private void enter() {
        AsistenChatgpt p = AsistenSetelan.plan(this);
        Map<String, String>[] got = new Map[1];
        Lembar wait = sheet(Kata.t("Menunggu ChatGPT")).text(Kata.f("Selesaikan di peramban. Sesudah itu kamu kembali ke sini sendiri; bila tidak, buka {0} lagi.", AsistenAgen.NAME));
        wait.main(Kata.t("Batalkan"), () -> {
            if (entering != null) entering.cancel();
        }).show();
        String[] why = new String[1];
        later(() -> {
            try {
                if (entering != null) entering.cancel();
                AsistenChatgpt.Masuk m = entering = p.new Masuk(AsistenAgen.NAME);
                // Peramban di depan: HP akan membekukan aplikasi ini, dan jawaban ChatGPT tertahan di pintunya.
                android.media.AudioTrack awake = AsistenPort.silence();
                runOnUiThread(() -> {
                    // Tab peramban di dalam tugas ini, bukan WebView: sandinya hanya terlihat peramban.
                    android.os.Bundle b = new android.os.Bundle();
                    b.putBinder("android.support.customtabs.extra.SESSION", null);
                    try {
                        startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(m.url)).putExtras(b));
                    } catch (android.content.ActivityNotFoundException e) {
                        m.cancel();
                        say(Kata.t("Tidak ada peramban di HP ini."));
                    }
                });
                Runnable front = () -> runOnUiThread(() -> startActivity(new Intent(this, TentangActivity.class).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP)));
                boolean[] came = new boolean[1];
                try {
                    m.finish(() -> {
                        came[0] = true;
                        front.run();
                    });
                } finally {
                    if (awake != null) awake.release();
                    if (!came[0]) front.run();
                }
                got[0] = p.models();
            } catch (IOException e) {
                android.util.Log.w("Voriella", "voriella: masuk", e);
                why[0] = Kata.t(e.getMessage());
            }
        }, null, () -> {
            wait.close();
            if (got[0] == null) {
                // Lembar, bukan pesan sekilas: pengguna baru kembali dari peramban.
                sheet(Kata.t("Belum tersambung")).text(why[0] == null ? Kata.t("Coba lagi") : why[0]).quiet(Kata.t("Tutup"), null).main(Kata.t("Coba lagi"), this::enter).show();
                return;
            }
            if (!got[0].containsKey(AsistenSetelan.chatgpt(this) ? AsistenSetelan.model(this) : "")) AsistenSetelan.chatgpt(this, got[0].keySet().iterator().next());
            AsistenJadwal.arm(this);
            AsistenActivity.go(null);
            draw();
            plan(got[0]);
        });
    }

    private boolean claude;

    private void keyed() {
        boolean ready = AsistenSetelan.keyed(this);
        claude = AsistenSetelan.claude(this);
        Lembar l = sheet(Kata.t("Layanan AI")).text(Kata.f("Yang kamu tulis dan hasil pekerjaan {0} dikirim ke layanan ini, dan pemakaiannya ditagih oleh mereka.", AsistenAgen.NAME)).secret();
        LinearLayout two = look.column();
        l.view(two, 14);
        EditText address = entry(this, l, Kata.t("Alamat"), AsistenSetelan.address(this), InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS | InputType.TYPE_TEXT_VARIATION_URI),
                model = entry(this, l, "Model", AsistenSetelan.own(this), InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS),
                key = entry(this, l, ready ? Kata.t("Kunci API (kosongkan bila tidak diganti)") : Kata.t("Kunci API"), "", InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS | InputType.TYPE_TEXT_VARIATION_PASSWORD),
                workspace = entry(this, l, Kata.t("ID workspace (hanya untuk kunci seluruh organisasi)"), AsistenSetelan.workspace(this), InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        workspace.setHint("wrkspc_…");
        for (EditText e : new EditText[] {address, model, key, workspace}) e.setSingleLine();
        pick(two, address, model, workspace, l);
        l.quiet(Kata.t("Batal"), null).check(Kata.t("Simpan"), () -> {
            String a = address.getText().toString().trim(), m = model.getText().toString().trim(), k = key.getText().toString().trim(), w = claude ? workspace.getText().toString().trim() : "";
            String why = AsistenOtak.wrong(a);
            if (why == null && m.isEmpty()) why = Kata.t("Nama model belum diisi.");
            try {
                if (k.isEmpty() && ready) {
                    // Kunci lama tidak boleh terkirim ke alamat baru.
                    if (!a.equals(AsistenSetelan.address(this))) why = why == null && !AsistenSetelan.key(this).isEmpty() ? Kata.t("Alamatnya diganti: isi kunci API untuk alamat ini.") : why;
                    else k = AsistenSetelan.key(this);
                }
                if (why == null && claude && k.isEmpty()) why = Kata.t("Kunci API belum diisi.");
                if (why == null && !k.matches("[\\x21-\\x7e]*")) why = Kata.t("Kunci API berisi huruf yang tidak sah.");
                if (why == null && !w.matches("(wrkspc_[A-Za-z0-9]+)?")) why = Kata.t("ID workspace harus diawali wrkspc_. Lihat di Claude Console, bagian Workspaces.");
                if (why != null) {
                    say(why);
                    return;
                }
                boolean changed = AsistenSetelan.gemma(this) || AsistenSetelan.chatgpt(this) || claude != AsistenSetelan.claude(this) || !m.equals(AsistenSetelan.own(this)) || !a.equals(AsistenSetelan.address(this));
                AsistenSetelan.save(this, claude, a, m, k, w);
                AsistenJadwal.arm(this);
                l.close();
                if (changed) AsistenActivity.go(null);
                if (getIntent().getBooleanExtra(BRAIN, false)) finish();
                else draw();
            } catch (GeneralSecurityException | IOException e) {
                say(Kata.t("Kunci API tidak bisa disimpan dengan aman di HP ini."));
            }
        }).show();
    }

    private void pick(LinearLayout two, EditText address, EditText model, EditText workspace, Lembar l) {
        for (View v : new View[] {workspace, (View) workspace.getTag()}) v.setVisibility(claude ? View.VISIBLE : View.GONE);
        two.removeAllViews();
        LinearLayout gpt = look.row("ChatGPT", Kata.t("Dengan langgananmu, tanpa kunci API"), look.icon(R.drawable.asisten_maju, look.text2, 20), v -> {
            l.close();
            plan(null);
        });
        gpt.setBackground(look.touch(look.area(look.card, 16, true), 16));
        two.addView(gpt);
        LinearLayout gem = look.row("Gemma", Kata.t("Di HP ini, tanpa internet dan tanpa biaya"), look.icon(R.drawable.asisten_maju, look.text2, 20), v -> {
            l.close();
            gemma();
        });
        gem.setBackground(look.touch(look.area(look.card, 16, true), 16));
        LinearLayout.LayoutParams g = new LinearLayout.LayoutParams(-1, -2);
        g.topMargin = look.dp(8);
        two.addView(gem, g);
        for (boolean own : new boolean[] {true, false}) {
            LinearLayout r = look.row(own ? "Claude" : Kata.t("Layanan lain"), own ? Kata.t("Dengan kunci API Anthropic") : Kata.t("Atau server sendiri, bentuk OpenAI"), own == claude ? look.icon(R.drawable.asisten_cek, look.accent, 24) : null, v -> {
                if (own == claude) return;
                claude = own;
                address.setText(own ? AsistenOtak.CLAUDE : "");
                model.setText(own ? AsistenOtak.MODEL : "");
                pick(two, address, model, workspace, l);
            });
            r.setPadding(look.dp(14), look.dp(8), look.dp(14), look.dp(8));
            r.setBackground(look.touch(look.area(own == claude ? look.high : look.card, 16, true), 16));
            r.setSelected(own == claude);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
            p.topMargin = look.dp(8);
            two.addView(r, p);
        }
    }
}
