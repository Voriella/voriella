package id.voriella.voriella;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.net.URL;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Sign in with ChatGPT: memakai langganan ChatGPT pengguna, lewat jalur OpenAI untuk aplikasi sumber terbuka dan pribadi yang berjalan di
 * perangkat sendiri (developers.openai.com/siwc/token-sharing-open-source). Tanpa Android di dalamnya, supaya uji bisa menjalankannya.
 * Tokennya hanya ada di sini dan di simpanan yang disandikan: ruang Voriella tidak pernah melihatnya.
 */
final class AsistenChatgpt implements AsistenOtak.Token {
    static final String ISSUER = "https://auth.openai.com", API = "https://api.openai.com/v1", USAGE = "https://chatgpt.com/settings/usage", ENDED = "Masuk ChatGPT-nya sudah berakhir. Masuk lagi di Layanan AI.";
    private static final String NEW = "dynamic_agent_client", DIRECT = "chatgpt.tokens.use.direct", BACK = "/auth/callback";
    private static final int PORT = 1455, PATIENCE = 10 * 60_000;

    interface Store {
        String read() throws GeneralSecurityException, IOException;

        void write(String s) throws GeneralSecurityException, IOException;
    }

    private final Store store;
    private final String issuer, api;

    AsistenChatgpt(Store store, String issuer, String api) {
        this.store = store;
        this.issuer = issuer;
        this.api = api;
    }

    // ---- Simpanan: perangkat, klien, surel, id, akses, segar, habis ----

    private JSONObject state() throws IOException {
        try {
            String s = store.read();
            return s.isEmpty() ? new JSONObject() : new JSONObject(s);
        } catch (GeneralSecurityException | JSONException e) {
            throw new AsistenOtak.Trouble(ENDED);
        }
    }

    private void state(JSONObject o) throws IOException {
        try {
            store.write(o.toString());
        } catch (GeneralSecurityException e) {
            throw new AsistenOtak.Trouble(Kata.t("Hasil masuknya tidak bisa disimpan dengan aman di HP ini."));
        }
    }

    boolean in() {
        try {
            return state().has("segar");
        } catch (IOException e) {
            return false;
        }
    }

    String email() {
        try {
            return state().optString("surel");
        } catch (IOException e) {
            return "";
        }
    }

    // ---- Masuk ----

    /** Satu kali percobaan masuk. Pendengarnya sudah siap sebelum peramban dibuka. */
    final class Masuk {
        final String url;
        private final String verifier = random(), state = random(), nonce = random(), client, back;
        private final ServerSocket door;

        Masuk(String app) throws IOException {
            synchronized (AsistenChatgpt.class) {
                JSONObject s;
                try {
                    s = state();
                } catch (AsistenOtak.Trouble e) {
                    s = new JSONObject();
                }
                InetAddress here = InetAddress.getByAddress(new byte[] {127, 0, 0, 1});
                ServerSocket d;
                try {
                    d = new ServerSocket(PORT, 5, here);
                } catch (IOException e) {
                    d = new ServerSocket(0, 5, here);
                }
                door = d;
                try {
                    if (!s.has("perangkat")) state(s.put("perangkat", UUID.randomUUID().toString()));
                    back = "http://127.0.0.1:" + door.getLocalPort() + BACK;
                    client = s.optString("klien");
                    Map<String, String> q = new LinkedHashMap<>();
                    q.put("client_id", client.isEmpty() ? NEW : client);
                    if (client.isEmpty()) q.put("agent_name_hint", app);
                    else if (!s.optString("surel").isEmpty()) q.put("login_hint", s.optString("surel"));
                    q.put("ext_agent_host_id", "urn:uuid:" + s.getString("perangkat"));
                    q.put("response_type", "code");
                    q.put("redirect_uri", back);
                    q.put("resource", API);
                    q.put("scope", "openid profile email offline_access resource.invoke " + DIRECT);
                    q.put("state", state);
                    q.put("nonce", nonce);
                    q.put("code_challenge_method", "S256");
                    q.put("code_challenge", b64(MessageDigest.getInstance("SHA-256").digest(verifier.getBytes(StandardCharsets.US_ASCII))));
                    url = issuer + "/api/accounts/authorize?" + form(q);
                } catch (JSONException | GeneralSecurityException | IOException e) {
                    door.close();
                    throw new IOException(e);
                }
            }
        }

        void cancel() {
            try {
                door.close();
            } catch (IOException ignored) {
            }
        }

        /** Menunggu peramban kembali, lalu menukar kodenya. */
        void finish() throws IOException {
            finish(() -> { });
        }

        /** back: dijalankan begitu peramban kembali, sebelum ke jaringan. Android memutus jaringan aplikasi yang tertutup peramban. */
        void finish(Runnable front) throws IOException {
            Map<String, String> got = null;
            long until = System.nanoTime() + PATIENCE * 1_000_000L;
            try (ServerSocket d = door) {
                while (got == null) {
                    long left = (until - System.nanoTime()) / 1_000_000;
                    if (left <= 0) throw new SocketTimeoutException();
                    d.setSoTimeout((int) left);
                    try (Socket s = d.accept()) {
                        s.setSoTimeout(5000);
                        got = answer(s);
                    } catch (SocketTimeoutException e) {
                        if (System.nanoTime() >= until) throw e;
                    } catch (IOException e) {
                        if (d.isClosed()) throw e;
                    }
                }
            } catch (SocketTimeoutException e) {
                throw new AsistenOtak.Trouble(Kata.t("Terlalu lama menunggu. Coba masuk lagi."));
            } catch (IOException e) {
                throw new AsistenOtak.Trouble(Kata.t("Masuk dibatalkan."));
            }
            front.run();
            String wrong = got.get("error"), issued = got.getOrDefault("client_id", client).trim();
            if (wrong != null) {
                if (wrong.equals("access_denied")) throw new AsistenOtak.Trouble(Kata.t("Kamu belum mengizinkannya di ChatGPT."));
                forget();
                throw new AsistenOtak.Trouble(Kata.f("ChatGPT menolak: {0}. Coba sekali lagi.", clip(wrong)));
            }
            if (!client.isEmpty() && !issued.equals(client)) {
                forget();
                throw new AsistenOtak.Trouble(Kata.t("Akunnya berbeda dari yang dulu. Coba sekali lagi untuk memakai akun itu."));
            }
            if (issued.isEmpty() || issued.equals(NEW) || got.getOrDefault("code", "").isEmpty()) throw new AsistenOtak.Trouble(Kata.t("Jawaban ChatGPT tidak lengkap. Coba lagi."));
            Map<String, String> q = new LinkedHashMap<>();
            q.put("grant_type", "authorization_code");
            q.put("client_id", issued);
            q.put("code", got.get("code"));
            q.put("code_verifier", verifier);
            q.put("redirect_uri", back);
            q.put("resource", API);
            try {
                JSONObject t = null;
                for (int i = 0; t == null; i++) try {
                    t = post("/api/accounts/oauth/token", q);
                } catch (java.net.UnknownHostException e) {
                    // Belum terkirim, jadi kodenya masih berlaku; jaringannya menyala sebentar sesudah aplikasinya di depan.
                    if (i == 8) throw new AsistenOtak.Trouble(Kata.t("ChatGPT tidak terjangkau. Periksa internet HP, lalu coba lagi."));
                    try {
                        Thread.sleep(700);
                    } catch (InterruptedException x) {
                        throw new IOException(x);
                    }
                }
                String id = t.getString("id_token");
                // Tokennya datang langsung dari penerbitnya lewat TLS: OpenID Connect Core 3.1.3.7 membolehkan itu menggantikan pemeriksaan tanda tangan.
                JSONObject who = new JSONObject(new String(Base64.getUrlDecoder().decode(id.split("\\.")[1]), StandardCharsets.UTF_8));
                Object aud = who.get("aud");
                boolean mine = aud instanceof JSONArray ? ((JSONArray) aud).length() == 1 && issued.equals(((JSONArray) aud).optString(0)) : issued.equals(aud);
                if (!mine || !issuer.equals(who.getString("iss")) || !nonce.equals(who.optString("nonce")) || who.getLong("exp") * 1000 < System.currentTimeMillis())
                    throw new AsistenOtak.Trouble(Kata.t("Jawaban ChatGPT tidak cocok dengan permintaan ini. Periksa jam HP, lalu coba lagi."));
                synchronized (AsistenChatgpt.class) {
                    JSONObject s = state();
                    take(s, t);
                    state(s.put("klien", issued).put("surel", who.optString("email")));
                }
            } catch (JSONException | IllegalArgumentException | ArrayIndexOutOfBoundsException e) {
                throw new AsistenOtak.Trouble(Kata.t("Jawaban ChatGPT tidak bisa dibaca. Coba lagi."));
            }
        }

        /** Null bila bukan panggilan balik dari percobaan ini. */
        private Map<String, String> answer(Socket s) throws IOException {
            InputStream in = s.getInputStream();
            ByteArrayOutputStream line = new ByteArrayOutputStream();
            for (int c; (c = in.read()) >= 0 && c != '\n' && line.size() < 16384; ) line.write(c);
            String[] first = line.toString("UTF-8").trim().split(" ");
            Map<String, String> q = new HashMap<>();
            boolean ours = first.length > 1 && first[0].equals("GET") && first[1].startsWith(BACK + "?");
            if (ours) for (String p : first[1].substring(BACK.length() + 1).split("&")) {
                int at = p.indexOf('=');
                try {
                    if (at > 0) q.put(p.substring(0, at), URLDecoder.decode(p.substring(at + 1), "UTF-8"));
                } catch (IllegalArgumentException ignored) {
                    // bukan dari ChatGPT
                }
            }
            ours &= MessageDigest.isEqual(state.getBytes(StandardCharsets.US_ASCII), q.getOrDefault("state", "").getBytes(StandardCharsets.UTF_8));
            String say = !ours ? Kata.t("Halaman ini tidak ada.") : q.containsKey("error") ? Kata.t("Belum tersambung. Kembali ke Voriella.") : Kata.t("Sudah. Kembali ke Voriella.");
            byte[] b = ("<!doctype html><html lang=id><meta charset=utf-8><meta name=viewport content='width=device-width'><title>Voriella</title>"
                    + "<body style='background:#191727;color:#eae8ef;font:20px system-ui;display:grid;place-items:center;height:90vh;margin:0'><p>" + say).getBytes(StandardCharsets.UTF_8);
            s.getOutputStream().write(("HTTP/1.1 " + (ours ? "200 OK" : "404 Not Found") + "\r\nContent-Type: text/html; charset=utf-8\r\nCache-Control: no-store\r\nReferrer-Policy: no-referrer\r\nConnection: close\r\nContent-Length: " + b.length + "\r\n\r\n").getBytes(StandardCharsets.US_ASCII));
            s.getOutputStream().write(b);
            s.getOutputStream().flush();
            return ours ? q : null;
        }
    }

    /** Pendaftaran lamanya tidak dipakai lagi: berikutnya mendaftar baru. */
    void forget() throws IOException {
        synchronized (AsistenChatgpt.class) {
            JSONObject s = state(), n = new JSONObject();
            try {
                state(s.has("perangkat") ? n.put("perangkat", s.getString("perangkat")) : n);
            } catch (JSONException e) {
                throw new IOException(e);
            }
        }
    }

    // ---- Token ----

    private static void take(JSONObject s, JSONObject t) throws JSONException, AsistenOtak.Trouble {
        if (t.has("scope") && !(" " + t.getString("scope") + " ").contains(" " + DIRECT + " ")) throw new AsistenOtak.Trouble(Kata.t("Pemakaian langganan ChatGPT belum diizinkan. Masuk lagi dan izinkan."));
        s.put("akses", t.getString("access_token")).put("segar", t.getString("refresh_token")).put("habis", System.currentTimeMillis() + t.getLong("expires_in") * 1000);
        if (!t.optString("id_token").isEmpty()) s.put("id", t.getString("id_token"));
    }

    /** Token segarnya berganti tiap dipakai, jadi hanya satu yang boleh memperbarui pada satu waktu. */
    @Override
    public String get(String refused) throws IOException {
        synchronized (AsistenChatgpt.class) {
            JSONObject s = state();
            if (!s.has("segar")) throw new AsistenOtak.Trouble(ENDED);
            String now = s.optString("akses");
            if (!now.equals(refused) && s.optLong("habis") - System.currentTimeMillis() > 3 * 60_000) return now;
            Map<String, String> q = new LinkedHashMap<>();
            q.put("grant_type", "refresh_token");
            q.put("client_id", s.optString("klien"));
            q.put("refresh_token", s.optString("segar"));
            q.put("resource", API);
            try {
                JSONObject t = post("/api/accounts/oauth/token", q);
                take(s, t);
                state(s);
                return s.getString("akses");
            } catch (Refused e) {
                if (!e.code.matches("invalid_grant|invalid_refresh_token|token_expired|refresh_token_(expired|invalidated|reused)")) throw e;
                drop(s);
                throw new AsistenOtak.Trouble(ENDED);
            } catch (JSONException e) {
                throw new AsistenOtak.Trouble(Kata.t("Jawaban ChatGPT tidak bisa dibaca. Coba lagi."));
            }
        }
    }

    private void drop(JSONObject s) throws IOException {
        for (String k : new String[] {"akses", "segar", "habis", "id"}) s.remove(k);
        state(s);
    }

    /** Null bila izinnya sudah dicabut di OpenAI, atau yang harus diketahui pengguna. */
    String leave() throws IOException {
        synchronized (AsistenChatgpt.class) {
            JSONObject s = state();
            String t = s.optString("segar"), told = null;
            if (!t.isEmpty()) try {
                String at = read("GET", issuer + "/.well-known/openid-configuration", null, null).getString("revocation_endpoint");
                if (!at.startsWith(issuer + "/")) throw new IOException("alamat");
                Map<String, String> q = new LinkedHashMap<>();
                q.put("token", t);
                q.put("token_type_hint", "refresh_token");
                q.put("client_id", s.optString("klien"));
                read("POST", at, form(q), null);
            } catch (IOException | JSONException e) {
                told = Kata.t("Sudah keluar di HP ini, tetapi izinnya belum tentu tercabut. Putuskan juga di setelan ChatGPT.");
            }
            drop(s);
            return told;
        }
    }

    /** Model yang boleh dipakai langganannya: nama di OpenAI, lalu nama untuk dibaca. */
    Map<String, String> models() throws IOException {
        Map<String, String> all = new LinkedHashMap<>();
        try {
            String key = get(null);
            JSONObject o;
            try {
                o = read("GET", api + "/models", null, key);
            } catch (Refused e) {
                if (e.status != 401) throw e;
                o = read("GET", api + "/models", null, get(key));
            }
            JSONArray l = o.optJSONArray("models");
            if (l == null) l = o.getJSONArray("data");
            for (int i = 0; i < l.length(); i++) {
                JSONObject m = l.getJSONObject(i);
                String id = m.optString("slug", m.optString("id"));
                if (!id.isEmpty() && m.optString("visibility", "list").equals("list")) all.put(id, m.optString("display_name", id));
            }
        } catch (JSONException e) {
            throw new AsistenOtak.Trouble(Kata.t("Daftar model ChatGPT tidak bisa dibaca."));
        }
        if (all.isEmpty()) throw new AsistenOtak.Trouble(Kata.t("Langganan ini tidak punya model yang bisa dipakai di sini."));
        return all;
    }

    // ---- Jaringan ----

    private static final class Refused extends IOException {
        final int status;
        final String code;

        Refused(int status, String code) {
            super(Kata.f("ChatGPT menolak ({0}{1}). Coba lagi.", status, (code.isEmpty() ? "" : ": " + clip(code))));
            this.status = status;
            this.code = code;
        }
    }

    private JSONObject post(String path, Map<String, String> q) throws IOException {
        return read("POST", issuer + path, form(q), null);
    }

    private static JSONObject read(String how, String url, String body, String key) throws IOException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            c.setRequestMethod(how);
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(15000);
            c.setReadTimeout(30000);
            c.setRequestProperty("Accept", "application/json");
            if (key != null) c.setRequestProperty("Authorization", "Bearer " + key);
            if (body != null) {
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded");
                c.getOutputStream().write(body.getBytes(StandardCharsets.UTF_8));
            }
            int code = c.getResponseCode();
            StringBuilder b = new StringBuilder();
            InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
            if (in != null) try (BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                for (int k; b.length() < 4 << 20 && (k = r.read()) >= 0; ) b.append((char) k);
            }
            JSONObject o;
            try {
                o = b.toString().trim().isEmpty() ? new JSONObject() : new JSONObject(b.toString());
            } catch (JSONException e) {
                if (code == 200) throw new AsistenOtak.Trouble(Kata.t("Jawaban ChatGPT tidak bisa dibaca. Coba lagi."));
                o = new JSONObject();
            }
            if (code != 200) {
                JSONObject e = o.optJSONObject("error");
                throw new Refused(code, e == null ? o.optString("error") : e.optString("code", e.optString("type")));
            }
            return o;
        } finally {
            c.disconnect();
        }
    }

    private static String clip(String s) {
        return s.replaceAll("[^A-Za-z0-9_. -]", "").substring(0, Math.min(60, s.replaceAll("[^A-Za-z0-9_. -]", "").length()));
    }

    private static String random() {
        byte[] b = new byte[32];
        new SecureRandom().nextBytes(b);
        return b64(b);
    }

    private static String b64(byte[] b) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    private static String form(Map<String, String> q) throws IOException {
        StringBuilder b = new StringBuilder();
        for (Map.Entry<String, String> e : q.entrySet()) b.append(b.length() == 0 ? "" : "&").append(e.getKey()).append('=').append(URLEncoder.encode(e.getValue(), "UTF-8"));
        return b.toString();
    }
}
