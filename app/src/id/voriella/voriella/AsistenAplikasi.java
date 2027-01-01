package id.voriella.voriella;

import android.content.ComponentName;
import android.content.Context;
import android.content.pm.LauncherActivityInfo;
import android.content.pm.LauncherApps;
import android.os.Process;
import android.os.UserHandle;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Satu aplikasi HP yang bisa dibuka. */
final class AsistenAplikasi {
    final String name;
    private ComponentName app;
    private UserHandle user;

    AsistenAplikasi(String name) {
        this.name = name;
    }

    static List<AsistenAplikasi> phone(Context c) {
        List<AsistenAplikasi> all = new ArrayList<>();
        LauncherApps l = c.getSystemService(LauncherApps.class);
        for (UserHandle u : l.getProfiles()) try {
            for (LauncherActivityInfo i : l.getActivityList(null, u)) {
                if (i.getComponentName().getPackageName().equals(c.getPackageName())) continue;
                AsistenAplikasi a = new AsistenAplikasi(i.getLabel() + (u.equals(Process.myUserHandle()) ? "" : " 2"));
                a.app = i.getComponentName();
                a.user = u;
                all.add(a);
            }
        } catch (RuntimeException ignored) {
            // profil yang terkunci dilewati
        }
        return all;
    }

    String pack() {
        return app.getPackageName();
    }

    void open(Context c) {
        c.getSystemService(LauncherApps.class).startMainActivity(app, user, null, null);
    }

    static String plain(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT).trim();
    }

    /** 0: tidak cocok; 9: persis; di antaranya awal nama, awal kata, singkatan, tengah. */
    int fits(String wanted) {
        String all = plain(name), q = plain(wanted);
        if (all.equals(q)) return 9;
        if (all.startsWith(q)) return 4;
        StringBuilder first = new StringBuilder();
        boolean word = false;
        for (String w : plain(name.replaceAll("(?<=\\p{Ll})(?=\\p{Lu})", " ")).split("[^\\p{L}\\p{N}]+")) {
            if (w.isEmpty()) continue;
            first.append(w.charAt(0));
            word |= w.startsWith(q);
        }
        return word ? 3 : q.length() > 1 && first.toString().contains(q) ? 2 : all.contains(q) ? 1 : 0;
    }
}
