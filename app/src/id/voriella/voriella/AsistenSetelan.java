package id.voriella.voriella;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Model mana yang ditanya. Kunci API-nya disandikan dengan kunci yang tidak bisa keluar dari Android Keystore. */
final class AsistenSetelan {
    private static final String NAME = "asisten";

    private AsistenSetelan() { }

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(NAME, Context.MODE_PRIVATE);
    }

    private static SecretKey secret() throws GeneralSecurityException, IOException {
        KeyStore s = KeyStore.getInstance("AndroidKeyStore");
        s.load(null);
        SecretKey k = (SecretKey) s.getKey(NAME, null);
        if (k != null) return k;
        KeyGenerator g = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        g.init(new KeyGenParameterSpec.Builder(NAME, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).setKeySize(256).build());
        return g.generateKey();
    }

    static boolean claude(Context c) {
        return prefs(c).getBoolean("claude", true);
    }

    static String address(Context c) {
        return prefs(c).getString("alamat", AsistenOtak.CLAUDE);
    }

    static String workspace(Context c) {
        return prefs(c).getString("workspace", "");
    }

    /** Model yang sedang dipakai. */
    static String model(Context c) {
        return gemma(c) ? AsistenGemma.NAME : chatgpt(c) ? prefs(c).getString("gpt_model", "") : own(c);
    }

    /** Model di layanan yang memakai kunci API. */
    static String own(Context c) {
        return prefs(c).getString("model", AsistenOtak.MODEL);
    }

    /** Gemma di HP ini, bukan layanan di internet. Pilihan layanannya yang lama tetap tersimpan. */
    static boolean gemma(Context c) {
        return prefs(c).getBoolean("gemma", false);
    }

    static void gemma(Context c, boolean on) {
        prefs(c).edit().putBoolean("gemma", on).apply();
    }

    /** Langganan ChatGPT yang dipakai, bukan kunci API. */
    static boolean chatgpt(Context c) {
        return !gemma(c) && prefs(c).getBoolean("chatgpt", false);
    }

    static void chatgpt(Context c, String model) {
        prefs(c).edit().putBoolean("gemma", false).putBoolean("chatgpt", true).putString("gpt_model", model).apply();
    }

    static void noChatgpt(Context c) {
        prefs(c).edit().putBoolean("chatgpt", false).apply();
    }

    static AsistenChatgpt plan(Context x) {
        Context c = x.getApplicationContext();
        return new AsistenChatgpt(new AsistenChatgpt.Store() {
            @Override
            public String read() throws GeneralSecurityException, IOException {
                return open(prefs(c).getString("gpt", ""));
            }

            @Override
            public void write(String s) throws GeneralSecurityException, IOException {
                // commit: token lama sudah tidak berlaku begitu yang baru diterima.
                if (!prefs(c).edit().putString("gpt", seal(s)).commit()) throw new IOException("simpan");
            }
        }, AsistenChatgpt.ISSUER, AsistenChatgpt.API);
    }

    static boolean ready(Context c) {
        return gemma(c) || chatgpt(c) || keyed(c);
    }

    static boolean keyed(Context c) {
        return prefs(c).contains("siap");
    }

    private static String seal(String s) throws GeneralSecurityException, IOException {
        Cipher x = Cipher.getInstance("AES/GCM/NoPadding");
        x.init(Cipher.ENCRYPT_MODE, secret());
        byte[] b = x.doFinal(s.getBytes(StandardCharsets.UTF_8));
        return Base64.encodeToString(x.getIV(), Base64.NO_WRAP) + " " + Base64.encodeToString(b, Base64.NO_WRAP);
    }

    static void save(Context c, boolean claude, String address, String model, String key, String workspace) throws GeneralSecurityException, IOException {
        prefs(c).edit().putBoolean("gemma", false).putBoolean("chatgpt", false).putBoolean("claude", claude).putString("alamat", address).putString("model", model).putBoolean("siap", true)
                .putString("kunci", seal(key)).putString("workspace", claude ? workspace : "").apply();
    }

    static String key(Context c) throws GeneralSecurityException, IOException {
        return open(prefs(c).getString("kunci", ""));
    }

    private static String open(String s) throws GeneralSecurityException, IOException {
        String[] v = s.split(" ");
        if (v.length != 2) return "";
        Cipher x = Cipher.getInstance("AES/GCM/NoPadding");
        x.init(Cipher.DECRYPT_MODE, secret(), new GCMParameterSpec(128, Base64.decode(v[0], Base64.NO_WRAP)));
        return new String(x.doFinal(Base64.decode(v[1], Base64.NO_WRAP)), StandardCharsets.UTF_8);
    }

    static AsistenOtak brain(Context c) throws GeneralSecurityException, IOException {
        if (chatgpt(c)) return new AsistenOtak(plan(c), AsistenChatgpt.API, model(c));
        AsistenOtak b = new AsistenOtak(claude(c), address(c), key(c), model(c));
        b.workspace = workspace(c);
        return b;
    }
}
