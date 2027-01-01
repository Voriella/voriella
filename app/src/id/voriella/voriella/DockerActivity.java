package id.voriella.voriella;

import android.graphics.Typeface;
import android.os.Bundle;
import android.view.View;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Docker di ruangnya: container, image, dan yang dipakainya di penyimpanan. */
public final class DockerActivity extends Dasar {
    private static final Pattern PORT = Pattern.compile(":(\\d{2,5})->");
    private static final String CUT = "=====";

    private LinearLayout body;
    private List<JSONObject> boxes, images;  // null: belum dibaca
    private String size = "", wrong;
    private boolean loading, missing;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        head("Docker", Kata.f("Di ruang kerja {0}", AsistenAgen.NAME), null);
        body = look.column();
        body.setPadding(look.dp(16), 0, look.dp(16), look.dp(24));
        ScrollView s = new ScrollView(this);
        s.addView(body);
        root.addView(s, new LinearLayout.LayoutParams(-1, 0, 1));
    }

    @Override
    protected void onResume() {
        super.onResume();
        load();
    }

    private static List<JSONObject> list(String s) throws JSONException {
        List<JSONObject> l = new ArrayList<>();
        for (String x : s.split("\n")) if (x.startsWith("{")) l.add(new JSONObject(x));
        return l;
    }

    private void load() {
        AsistenDiri self = AsistenDiri.get(this);
        if (!self.installed() || loading) {
            draw();
            return;
        }
        loading = true;
        draw();
        later(() -> {
            wrong = null;
            try {
                LinuxRun r = self.run("command -v docker >/dev/null || exit 44; docker ps -a --format '{{json .}}' 2>&1 || exit 45; echo " + CUT + "; docker images --format '{{json .}}'; echo " + CUT + "; du -sh /var/lib/docker/ | cut -f1", 90, null);
                missing = r.code == 44;
                if (missing) return;
                String[] p = r.out.split(CUT + "\n", -1);
                if (r.code != 0 || p.length < 3) throw new IOException(r.out.trim().substring(0, Math.min(300, r.out.trim().length())));
                boxes = list(p[0]);
                images = list(p[1]);
                size = p[2].trim();
            } catch (Exception e) {
                wrong = Kata.f("Docker belum menjawab. {0}", e.getMessage() == null ? "" : e.getMessage());
            }
        }, null, () -> {
            loading = false;
            draw();
        });
    }

    /** Satu perintah, lalu dibaca lagi. */
    private void act(String line, int seconds, String done) {
        if (loading) return;
        loading = true;
        draw();
        later(() -> {
            LinuxRun r = AsistenDiri.get(this).run(line + " 2>&1", seconds, null);
            String s = r.out.trim();
            if (r.code != 0) throw new IOException(Kata.f("Belum berhasil. {0}", s.substring(Math.max(0, s.length() - 300))));
        }, done, () -> {
            loading = false;
            load();
        });
    }

    private void word(String s) {
        TextView t = look.text(s, 15.5f, look.text2, false);
        t.setLineSpacing(0, 1.15f);
        t.setPadding(look.dp(4), look.dp(6), look.dp(4), look.dp(10));
        body.addView(t);
    }

    private void pill(String s, Runnable r) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(-1, -2);
        p.topMargin = look.dp(8);
        body.addView(look.pill(s, true, v -> r.run()), p);
    }

    private TextView end(String s) {
        return look.text(s, 15, look.accent, true);
    }

    private void draw() {
        body.removeAllViews();
        AsistenDiri self = AsistenDiri.get(this);
        if (!self.installed()) {
            word(Kata.t("Docker berjalan di ruang kerjanya, yang belum disiapkan."));
            pill(Kata.t("Siapkan ruang kerjanya"), () -> TentangActivity.prepare(this, this::load));
            return;
        }
        if (missing) {
            word(Kata.t("Ruang ini dibuat sebelum Docker ikut dipasang. Unduhannya sekitar 100 MB, sekali saja."));
            if (loading) word(Kata.t("Sedang dikerjakan…"));
            else pill(Kata.t("Pasang Docker"), () -> act(AsistenDiri.DOCKER, 600, Kata.t("Docker siap.")));
            return;
        }
        if (loading) word(boxes == null ? Kata.t("Menyalakan Docker, bisa sampai setengah menit…") : Kata.t("Sedang dikerjakan…"));
        else if (wrong != null) {
            word(wrong);
            pill(Kata.t("Coba lagi"), this::load);
        }
        if (boxes == null) return;

        body.addView(look.group("Container"));
        LinearLayout b = look.box();
        body.addView(b);
        for (JSONObject o : boxes) {
            boolean on = o.optString("State").equals("running");
            String id = o.optString("ID"), name = o.optString("Names");
            TextView t = end(on ? Kata.t("Hentikan") : Kata.t("Jalankan"));
            t.setPadding(look.dp(8), look.dp(12), 0, look.dp(12));
            t.setOnClickListener(v -> act((on ? "docker stop -t 5 " : "docker start ") + safe(id), 60, null));
            b.addView(look.row(R.drawable.asisten_kotak, on ? look.green : look.text2, name, o.optString("Image") + "\n" + (on ? Kata.t("Berjalan") : Kata.t("Berhenti")), t, v -> box(o, on)));
        }
        b.addView(look.row(R.drawable.home_tambah, look.accent, Kata.t("Minta container baru"), Kata.t("Tulis apa yang mau dijalankan"), null, v -> {
            AsistenActivity.go(null);
            startActivity(AsistenActivity.of(this, Kata.t("Jalankan container ")));
        }));

        if (!images.isEmpty()) {
            body.addView(look.group("Image"));
            LinearLayout l = look.box();
            body.addView(l);
            for (JSONObject o : images) {
                String full = o.optString("Repository") + ":" + o.optString("Tag"), what = full.contains("<none>") ? o.optString("ID") : full;
                boolean used = false;
                for (JSONObject x : boxes) used |= x.optString("Image").equals(o.optString("Repository")) && o.optString("Tag").equals("latest") || x.optString("Image").equals(full) || x.optString("Image").equals(o.optString("ID"));
                l.addView(look.row(R.drawable.asisten_turun, look.blue, what, o.optString("Size") + (used ? Kata.t(", dipakai") : ""), used ? null : look.button(R.drawable.home_silang, Kata.t("Hapus image"), look.text2, 44, v -> sheet(Kata.f("Hapus image {0}?", what))
                        .text(Kata.t("Bisa diunduh lagi kapan saja.")).quiet(Kata.t("Jangan hapus"), null).main(Kata.t("Hapus"), () -> act("docker rmi " + safe(o.optString("ID")), 60, null)).show()), null));
            }
        }

        body.addView(look.group(Kata.t("Penyimpanan")));
        LinearLayout l = look.box();
        body.addView(l);
        l.addView(look.row(R.drawable.asisten_ruang, look.gold, Kata.f("Docker memakai {0}", size), Kata.t("Image, container, dan datanya"), end(Kata.t("Rapikan")), v -> sheet(Kata.t("Rapikan Docker?"))
                .text(Kata.t("Image yang tidak dipakai container mana pun dan sisa pembangunan dihapus. Container dan data yang disimpannya tidak disentuh.")).quiet(Kata.t("Jangan"), null)
                .main(Kata.t("Rapikan"), () -> act("docker image prune -af && docker builder prune -af", 120, Kata.t("Sudah rapi."))).show()));
    }

    private static String safe(String id) {
        if (!id.matches("[A-Za-z0-9_.:/-]{1,200}") || id.startsWith("-")) throw new IllegalArgumentException(id);
        return id;
    }

    private void box(JSONObject o, boolean on) {
        String id = safe(o.optString("ID")), name = o.optString("Names");
        Lembar l = sheet(name).text(o.optString("Image") + "\n" + o.optString("Status"));
        TreeSet<Integer> open = new TreeSet<>();
        for (Matcher m = PORT.matcher(o.optString("Ports")); m.find(); ) open.add(Integer.parseInt(m.group(1)));
        if (on) for (int port : open) if (port >= 1024 && port <= 65535) l.choice(Kata.f("Buka localhost:{0}", port), Kata.t("Di peramban HP ini"), () -> open(port, name));
        l.choice(Kata.t("Lihat catatannya"), Kata.t("200 baris terakhir"), () -> log(id, name));
        if (on) l.choice(Kata.t("Mulai ulang"), null, () -> act("docker restart -t 5 " + id, 60, null));
        l.choice(Kata.t("Hapus container"), Kata.t("Data di dalamnya ikut terhapus, kecuali yang di volume"), () -> sheet(Kata.f("Hapus container {0}?", name)).text(Kata.t("Ini tidak bisa dibatalkan."))
                .quiet(Kata.t("Jangan hapus"), null).main(Kata.t("Hapus"), () -> act("docker rm -f " + id, 60, null)).show());
        l.show();
    }

    private void open(int port, String name) {
        AsistenPort ports = AsistenDiri.get(this).ports;
        if (ports.all().contains(port)) browse("http://localhost:" + port);
        else sheet(Kata.f("Buka port {0} di HP ini?", port)).text(ports.asks()).quiet(Kata.t("Jangan"), null).main(Kata.t("Buka"), () -> {
            boolean[] up = new boolean[1];
            later(() -> up[0] = ports.open(port), null, () -> {
                if (up[0]) browse("http://localhost:" + port);
                else if (ports.all().contains(port)) say(Kata.f("{0} belum menjawab di port itu.", name));
            });
        }).show();
    }

    private void log(String id, String name) {
        String[] s = new String[1];
        later(() -> s[0] = AsistenDiri.get(this).run("docker logs --tail 200 " + id + " 2>&1 | tail -c 20000", 30, null).out.trim(), null, () -> {
            if (s[0] == null) return;
            TextView t = look.text(s[0].isEmpty() ? Kata.t("Belum ada catatan.") : s[0].replaceAll("\u001B\\[[;\\d]*[A-Za-z]", ""), 12, look.text, false);
            t.setTypeface(Typeface.MONOSPACE);
            t.setTextIsSelectable(true);
            HorizontalScrollView h = new HorizontalScrollView(this);
            h.addView(t);
            sheet(name).view(h, 10).main(Kata.t("Tutup"), null).show();
        });
    }
}
