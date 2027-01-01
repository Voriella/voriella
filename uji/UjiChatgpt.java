package id.voriella.voriella;

import com.sun.net.httpserver.HttpServer;

import org.json.JSONArray;
import org.json.JSONObject;

import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.URL;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

/** Masuk dengan ChatGPT, terhadap penerbit tiruan. */
public class UjiChatgpt {
    static int failed;
    static String saved = "", at, nonce = "", audience = "oaiapp_1", refusal, sharing = "openid resource.invoke chatgpt.tokens.use.direct";
    static final List<Map<String, String>> tokens = Collections.synchronizedList(new ArrayList<>());
    static final List<String> seen = Collections.synchronizedList(new ArrayList<>());
    static int serial;
    static long lasts = 3600;

    static void ok(String what, boolean good) {
        System.out.println((good ? "ok    " : "GAGAL ") + what);
        if (!good) failed++;
    }

    static Map<String, String> form(String s) throws Exception {
        Map<String, String> m = new HashMap<>();
        for (String p : s.split("&")) if (p.contains("=")) m.put(p.substring(0, p.indexOf('=')), URLDecoder.decode(p.substring(p.indexOf('=') + 1), "UTF-8"));
        return m;
    }

    static int browse(String url) throws Exception {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        return c.getResponseCode();
    }

    static String b64(String s) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(s.getBytes(StandardCharsets.UTF_8));
    }

    /** extra: yang dibawa peramban pulang. */
    static String enter(AsistenChatgpt p, String extra) throws Exception {
        AsistenChatgpt.Masuk m = p.new Masuk("Voriella");
        Map<String, String> q = form(m.url.substring(m.url.indexOf('?') + 1));
        seen.add(m.url);
        nonce = q.get("nonce");
        String[] out = new String[1];
        Thread t = new Thread(() -> {
            try { m.finish(); } catch (Exception e) { out[0] = e.getMessage(); }
        });
        t.start();
        ok("jalur asing dan state palsu tidak dilayani", browse(q.get("redirect_uri").replace("/auth/callback", "/favicon.ico")) == 404 && browse(q.get("redirect_uri") + "?code=x&state=palsu&client_id=oaiapp_9") == 404);
        browse(q.get("redirect_uri") + "?" + extra + "&state=" + q.get("state"));
        t.join(8000);
        ok("percobaannya selesai", !t.isAlive());
        if (!tokens.isEmpty() && out[0] == null) {
            Map<String, String> s = tokens.get(tokens.size() - 1);
            ok("PKCE cocok", b64s(MessageDigest.getInstance("SHA-256").digest(s.get("code_verifier").getBytes())).equals(q.get("code_challenge")) && s.get("redirect_uri").equals(q.get("redirect_uri")) && s.get("resource").equals("https://api.openai.com/v1"));
        }
        return out[0];
    }

    static String b64s(byte[] b) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    private static volatile String latest;

    public static void main(String[] a) throws Exception {
        HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        s.setExecutor(java.util.concurrent.Executors.newCachedThreadPool());
        s.createContext("/", x -> {
            String path = x.getRequestURI().getPath(), body = new String(x.getRequestBody().readAllBytes(), StandardCharsets.UTF_8), auth = x.getRequestHeaders().getFirst("Authorization");
            latest = body;
            seen.add(path + " " + auth);
            int code = 200;
            String r = "";
            try {
                if (path.endsWith("/oauth/token")) {
                    Map<String, String> q = form(body);
                    tokens.add(q);
                    if (refusal != null) {
                        code = 400;
                        r = new JSONObject().put("error", refusal).toString();
                    } else {
                        serial++;
                        r = new JSONObject().put("access_token", "akses" + serial).put("refresh_token", "segar" + serial).put("expires_in", lasts).put("scope", sharing)
                                .put("id_token", "x." + b64(new JSONObject().put("iss", at).put("aud", audience).put("nonce", nonce).put("exp", System.currentTimeMillis() / 1000 + 600).put("email", "a@b.c").toString()) + ".y").toString();
                    }
                } else if (path.endsWith("openid-configuration")) r = new JSONObject().put("revocation_endpoint", at + "/cabut").toString();
                else if (path.equals("/cabut")) seen.add("cabut " + form(body).get("token"));
                else if (path.equals("/v1/models")) r = new JSONObject().put("models", new JSONArray().put(new JSONObject().put("slug", "gpt-a").put("display_name", "GPT A").put("visibility", "list")).put(new JSONObject().put("slug", "gpt-b").put("visibility", "hide"))).toString();
                else if (path.equals("/v1/responses")) {
                    seen.add(body);
                    r = body.contains("function_call_output")
                            ? "data: {\"type\":\"response.output_text.delta\",\"delta\":\"Jadi\"}\n\ndata: {\"type\":\"response.output_item.done\",\"item\":{\"type\":\"message\",\"content\":[{\"type\":\"output_text\",\"text\":\"Jadi\"}]}}\n\ndata: {\"type\":\"response.completed\",\"response\":{}}\n\n"
                            : body.contains("habis") ? "data: {\"type\":\"response.failed\",\"response\":{\"error\":{\"code\":\"subscription_sharing_usage_limit_exceeded\"}}}\n\n"
                            : body.contains("putus") ? "data: {\"type\":\"response.output_text.delta\",\"delta\":\"Ja\"}\n\n"
                            : "data: {\"type\":\"response.output_item.done\",\"item\":{\"type\":\"function_call\",\"call_id\":\"c1\",\"name\":\"jam\",\"arguments\":\"{}\"}}\n\ndata: {\"type\":\"response.completed\",\"response\":{}}\n\n";
                }
            } catch (Exception e) {
                code = 500;
            }
            byte[] b = r.getBytes(StandardCharsets.UTF_8);
            x.sendResponseHeaders(code, b.length == 0 ? -1 : b.length);
            if (b.length > 0) x.getResponseBody().write(b);
            x.close();
        });
        s.start();
        at = "http://127.0.0.1:" + s.getAddress().getPort();
        AsistenChatgpt p = new AsistenChatgpt(new AsistenChatgpt.Store() {
            public String read() { return saved; }
            public void write(String t) { saved = t; }
        }, at, at + "/v1");
        ok("mula-mula belum masuk", !p.in());
        ok("ditolak pengguna", "Kamu belum mengizinkannya di ChatGPT.".equals(enter(p, "error=access_denied")) && !p.in());
        Map<String, String> q = form(seen.get(0).substring(seen.get(0).indexOf('?') + 1));
        ok("pendaftaran baru: " + q.keySet(), q.get("client_id").equals("dynamic_agent_client") && q.get("agent_name_hint").equals("Voriella") && q.get("ext_agent_host_id").matches("urn:uuid:[0-9a-f-]{36}") && q.get("redirect_uri").matches("http://127\\.0\\.0\\.1:\\d+/auth/callback") && q.get("scope").contains("chatgpt.tokens.use.direct"));
        audience = "orang-lain";
        String w = enter(p, "code=k&client_id=oaiapp_1");
        ok("token untuk aplikasi lain ditolak: " + w, w != null && !p.in());
        audience = "oaiapp_1";
        String all = sharing;
        sharing = "openid";
        w = enter(p, "code=k&client_id=oaiapp_1");
        ok("tanpa izin langganan ditolak: " + w, w != null && !p.in());
        sharing = all;
        w = enter(p, "code=k&client_id=oaiapp_1");
        ok("masuk: " + w, w == null && p.in() && p.email().equals("a@b.c") && tokens.get(tokens.size() - 1).get("client_id").equals("oaiapp_1"));
        int n = tokens.size();
        String first = p.get(null);
        ok("token yang masih berlaku dipakai lagi", first.equals(p.get(null)) && tokens.size() == n);
        String next = p.get(first);
        ok("yang ditolak diganti, token segarnya bergilir", !next.equals(first) && tokens.get(n).get("grant_type").equals("refresh_token") && tokens.get(n).get("refresh_token").equals("segar" + (serial - 1)) && saved.contains("segar" + serial));
        List<Thread> many = new ArrayList<>();
        Set<String> got = Collections.synchronizedSet(new HashSet<>());
        n = tokens.size();
        for (int i = 0; i < 6; i++) { Thread t = new Thread(() -> { try { got.add(p.get(next)); } catch (Exception e) { got.add("" + e); } }); many.add(t); t.start(); }
        for (Thread t : many) t.join();
        ok("enam peminta sekaligus, satu pembaruan", got.size() == 1 && tokens.size() == n + 1);
        ok("model: " + p.models(), p.models().equals(Map.of("gpt-a", "GPT A")));

        AsistenOtak b = new AsistenOtak(p, at + "/v1", "gpt-a");
        JSONArray tools = new JSONArray().put(new JSONObject().put("name", "jam").put("description", "Jam").put("input_schema", new JSONObject().put("type", "object").put("properties", new JSONObject())));
        JSONArray talk = new JSONArray().put(new JSONObject().put("role", "user").put("content", new JSONArray().put(new JSONObject().put("type", "text").put("text", "jam?"))));
        AsistenOtak.Said said = b.ask("S", tools, talk, t -> { });
        ok("mesin cadangan memanggil alat", said.stop.equals("tool_use") && said.content.getJSONObject(0).getString("id").equals("c1"));
        talk.put(new JSONObject().put("role", "assistant").put("content", said.content)).put(new JSONObject().put("role", "user").put("content", new JSONArray().put(new JSONObject().put("type", "tool_result").put("tool_use_id", "c1").put("content", "10.00"))));
        talk.put(new JSONObject().put("role", "user").put("content", new JSONArray().put(new JSONObject().put("type", "image").put("source", new JSONObject().put("type", "base64").put("media_type", "image/jpeg").put("data", "QUJD")))));
        StringBuilder heard = new StringBuilder();
        said = b.ask("S", tools, talk, heard::append);
        ok("gambar di mesin cadangan", latest.contains("input_image") && latest.replace("\\/", "/").contains("data:image/jpeg;base64,QUJD"));
        ok("lalu menjawab", said.stop.equals("end_turn") && heard.toString().equals("Jadi"));
        for (String[] c : new String[][] {{"habis", AsistenOtak.LIMIT}, {"putus", "Jawaban model terputus. Coba lagi."}}) try {
            b.ask("S", tools, new JSONArray().put(new JSONObject().put("role", "user").put("content", new JSONArray().put(new JSONObject().put("type", "text").put("text", c[0])))), t -> { });
            ok(c[0], false);
        } catch (AsistenOtak.Trouble e) {
            ok(c[0] + ": " + e.getMessage(), e.getMessage().equals(c[1]));
        }

        refusal = "server_error";
        try { p.get(p.get(null)); ok("gangguan", false); } catch (java.io.IOException e) { ok("gangguan sementara tidak menghapus masuknya", p.in()); }
        refusal = "invalid_grant";
        try { p.get(p.get(null)); ok("berakhir", false); } catch (AsistenOtak.Trouble e) { ok("berakhir: " + e.getMessage(), !p.in() && e.getMessage().equals(AsistenChatgpt.ENDED)); }
        refusal = null;
        w = enter(p, "code=k");
        q = form(seen.stream().filter(u -> u.contains("authorize?")).reduce((u, v) -> v).get().split("\\?")[1]);
        ok("masuk lagi dengan pendaftaran yang sama: " + w, w == null && p.in() && q.get("client_id").equals("oaiapp_1") && !q.containsKey("agent_name_hint") && q.get("login_hint").equals("a@b.c"));
        String last = "segar" + serial;
        ok("keluar dan dicabut", p.leave() == null && !p.in() && seen.contains("cabut " + last) && !saved.contains("segar" + serial) && !saved.contains("akses" + serial));
        AsistenChatgpt.Masuk m = p.new Masuk("Voriella");
        new Thread(() -> { try { Thread.sleep(300); } catch (InterruptedException e) { } m.cancel(); }).start();
        try { m.finish(); ok("batal", false); } catch (AsistenOtak.Trouble e) { ok("batal: " + e.getMessage(), e.getMessage().equals("Masuk dibatalkan.")); }
        s.stop(0);
        System.out.println(failed == 0 ? "SEMUA LULUS" : failed + " GAGAL");
        System.exit(failed == 0 ? 0 : 1);
    }
}
