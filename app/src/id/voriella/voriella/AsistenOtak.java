package id.voriella.voriella;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;

/**
 * Model yang ditanya: Claude (Messages API), langganan ChatGPT (Responses API), atau alamat mana pun yang memakai bentuk chat completions. Tanpa Android di dalamnya,
 * supaya uji bisa menjalankannya. Riwayat selalu berbentuk Messages API dan hanya ditambah, tidak pernah diubah: blok
 * thinking hanya berlaku di percakapan yang persis sama.
 */
final class AsistenOtak {
    static final String CLAUDE = "https://api.anthropic.com", MODEL = "claude-opus-5-6";
    private static final int ROOM = 32000;

    /** Kunci yang berganti sendiri. refused: yang baru saja ditolak, atau null. */
    interface Token {
        String get(String refused) throws IOException;
    }

    final boolean claude, chatgpt;
    private Token token;
    final String address, key, model;
    /** Hanya untuk Claude, dan hanya wajib bila kuncinya berlaku di seluruh organisasi. Kosong: tidak dikirim. */
    String workspace = "";
    private volatile HttpURLConnection open;
    private volatile boolean stopped;

    static final class Said {
        final JSONArray content = new JSONArray();
        String stop = "";
    }

    /** Galat yang boleh dibaca pengguna. */
    static final class Trouble extends IOException {
        Trouble(String s) {
            super(s);
        }
    }

    AsistenOtak(boolean claude, String address, String key, String model) {
        this.claude = claude;
        chatgpt = false;
        this.address = address;
        this.key = key;
        this.model = model;
    }

    /** Langganan ChatGPT. */
    AsistenOtak(Token token, String address, String model) {
        claude = false;
        chatgpt = true;
        this.token = token;
        this.address = address;
        key = "";
        this.model = model;
    }

    /** Null bila alamat ini boleh dipakai. Kunci tidak boleh lewat http ke luar jaringan sendiri. */
    static String wrong(String address) {
        URL u;
        try {
            u = new URL(address);
        } catch (IOException e) {
            return Kata.t("Alamat harus dimulai dengan https:// atau http://.");
        }
        String h = u.getHost();
        if (h.isEmpty() || u.getUserInfo() != null) return Kata.t("Alamat ini tidak lengkap.");
        if (u.getProtocol().equals("https")) return null;
        String n = "(\\d{1,3})";
        boolean near = h.equals("localhost") || h.matches("(127|10)\\." + n + "\\." + n + "\\." + n) || h.matches("192\\.168\\." + n + "\\." + n)
                || h.matches("172\\.(1[6-9]|2\\d|3[01])\\." + n + "\\." + n);
        return u.getProtocol().equals("http") && near ? null : Kata.t("Alamat di luar jaringan rumah harus memakai https://.");
    }

    private String url() {
        String a = address.replaceAll("/+$", "");
        return (a.endsWith("/v1") ? a : a + "/v1") + road();
    }

    private String road() {
        return claude ? "/messages" : chatgpt ? "/responses" : "/chat/completions";
    }

    private void sign(HttpURLConnection c, String refused) throws IOException {
        String k = chatgpt ? token.get(refused) : key;
        used = k;
        if (!k.isEmpty()) c.setRequestProperty("Authorization", "Bearer " + k);
    }

    /** Dikirim, dan sekali lagi dengan token baru bila yang lama ditolak. */
    static int code(AsistenOtak b, HttpURLConnection[] c, String path, String body, String beta, String version) throws IOException {
        c[0].getOutputStream().write(body.getBytes(StandardCharsets.UTF_8));
        int code = c[0].getResponseCode();
        if (code != 401 || !b.chatgpt) return code;
        String old = b.used;
        c[0].disconnect();
        c[0] = b.pass(path, body, beta, version, old);
        c[0].getOutputStream().write(body.getBytes(StandardCharsets.UTF_8));
        return c[0].getResponseCode();
    }

    private volatile String used;

    /** Yang tidak diterima jalur langganan dibuang, dan dua yang diwajibkannya dipasang. */
    static String forPlan(String body) throws JSONException {
        JSONObject o = new JSONObject(body);
        for (String k : new String[] {"max_output_tokens", "temperature", "top_p", "prompt_cache_retention", "prompt_cache_options", "service_tier"}) o.remove(k);
        return o.put("store", false).put("stream", true).toString();
    }

    /** Permintaan yang sudah jadi, dari Pi, tinggal dikirim: isinya ditulis pemanggil. Hanya ke titik yang satu ini, dengan kunci yang hanya ada di sini. */
    HttpURLConnection pass(String path, String body, String beta, String version) throws IOException {
        return pass(path, body, beta, version, null);
    }

    /** Berapa lama pass() boleh diam, dalam milidetik. */
    volatile int patience = 180000;

    private HttpURLConnection pass(String path, String body, String beta, String version, String refused) throws IOException {
        String why = wrong(address);
        if (why == null && !url().endsWith(path.replaceFirst("^/v1", ""))) why = "Jalur ini tidak dikenal.";
        if (why == null && !path.equals("/v1" + road())) why = "Jalur ini tidak dikenal.";
        if (why != null) throw new Trouble(why);
        HttpURLConnection c = (HttpURLConnection) new URL(url()).openConnection();
        c.setInstanceFollowRedirects(false);
        c.setConnectTimeout(15000);
        c.setReadTimeout(patience);
        c.setDoOutput(true);
        c.setFixedLengthStreamingMode(body.getBytes(StandardCharsets.UTF_8).length);
        c.setRequestProperty("Content-Type", "application/json");
        c.setRequestProperty("Accept-Encoding", "identity");  // dikirim sepotong-sepotong, apa adanya
        if (claude) {
            c.setRequestProperty("x-api-key", key);
            if (!workspace.isEmpty()) c.setRequestProperty("anthropic-workspace-id", workspace);
            c.setRequestProperty("anthropic-version", version == null ? "2023-06-01" : version);
            if (beta != null) c.setRequestProperty("anthropic-beta", beta);
        } else {
            sign(c, refused);
        }
        return c;
    }

    void stop() {
        stopped = true;
        HttpURLConnection c = open;
        if (c != null) new Thread(c::disconnect, "asisten-stop").start();
    }

    /** Satu jawaban, selagi datang diberitahukan ke {@code text}. */
    Said ask(String system, JSONArray tools, JSONArray messages, Consumer<String> text) throws IOException {
        String why = wrong(address);
        if (why != null) throw new Trouble(why);
        try {
            byte[] body = (claude ? forClaude(system, tools, messages) : chatgpt ? forChatgpt(system, tools, messages) : forOthers(system, tools, messages)).toString().getBytes(StandardCharsets.UTF_8);
            HttpURLConnection c = open = (HttpURLConnection) new URL(url()).openConnection();
            if (stopped) throw new Trouble("Dihentikan.");
            c.setInstanceFollowRedirects(false);  // kunci tidak ikut ke tempat lain
            c.setConnectTimeout(15000);
            c.setReadTimeout(180000);
            c.setDoOutput(true);
            c.setFixedLengthStreamingMode(body.length);
            c.setRequestProperty("Content-Type", "application/json");
            if (claude) {
                c.setRequestProperty("x-api-key", key);
                if (!workspace.isEmpty()) c.setRequestProperty("anthropic-workspace-id", workspace);
                c.setRequestProperty("anthropic-version", "2026-10-21");
                if (fallback()) c.setRequestProperty("anthropic-beta", "server-side-fallback-2026-07-01");
            } else {
                sign(c, null);
            }
            c.getOutputStream().write(body);
            int code = c.getResponseCode();
            if (code != 200) throw new Trouble(told(code, c.getErrorStream(), chatgpt));
            try (BufferedReader in = new BufferedReader(new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8))) {
                return claude ? readClaude(in, text) : chatgpt ? readChatgpt(in, text) : readOthers(in, text);
            }
        } catch (JSONException e) {
            throw new Trouble(Kata.t("Jawaban model tidak bisa dibaca. Coba lagi."));
        } catch (Trouble e) {
            throw e;
        } catch (IOException e) {
            throw stopped ? new Trouble("Dihentikan.") : new Trouble(Kata.f("Model tidak terhubung. Periksa internet dan alamatnya. ({0})", e.getClass().getSimpleName()));
        } finally {
            HttpURLConnection c = open;
            open = null;
            if (c != null) c.disconnect();
        }
    }

    static final String LIMIT = "Jatah pemakaian ChatGPT-mu habis. Lihat kapan pulih di chatgpt.com/settings/usage, atau ganti layanan AI.";

    static String told(int code, InputStream err, boolean chatgpt) {
        String said = "", kind = "";
        if (err != null) try (BufferedReader in = new BufferedReader(new InputStreamReader(err, StandardCharsets.UTF_8))) {
            StringBuilder b = new StringBuilder();
            for (int c; b.length() < 4000 && (c = in.read()) >= 0; ) b.append((char) c);
            JSONObject e = new JSONObject(b.toString()).optJSONObject("error");
            if (e != null) {
                said = e.optString("message");
                kind = e.optString("code");
            }
        } catch (IOException | JSONException ignored) {
            // kodenya saja
        }
        if (chatgpt) {
            if (kind.contains("usage_limit_exceeded") || code == 429 && kind.isEmpty()) return LIMIT;
            if (kind.contains("not_eligible")) return Kata.t("Langganan ChatGPT ini tidak bisa dipakai di aplikasi lain. Pilih layanan AI yang lain.");
            if (code == 401 || kind.contains("invalid_user")) return AsistenChatgpt.ENDED;
        }
        // Kunci seluruh organisasi tanpa ID workspace, atau ID yang salah.
        boolean lost = !chatgpt && (code == 400 && said.contains("anthropic-workspace-id") || code == 404 && said.startsWith("Workspace "));
        String what = lost ? (code == 400 ? Kata.t("Kunci API ini perlu ID workspace yang benar. Isi di setelan.")
                : Kata.t("Kunci API ini tidak bisa dipakai di workspace itu. Periksa ID workspace di setelan.")) : chatgpt && code == 403 ? Kata.t("ChatGPT menolak pemakaian ini.") : code == 401 || code == 403 ? Kata.t("Kunci API ditolak. Periksa di setelan.")
                : code == 404 ? Kata.t("Alamat atau nama model tidak ditemukan.") : code == 429 ? Kata.t("Batas pemakaian model tercapai. Coba lagi nanti.")
                : code >= 500 ? Kata.t("Layanan model sedang bermasalah. Coba lagi.") : Kata.t("Model menolak permintaan ini.");
        return what + " (" + code + (said.isEmpty() ? "" : ": " + said.substring(0, Math.min(300, said.length()))) + ")";
    }

    // ---- Claude ----

    /** Permintaan yang ditolak penyaring diulang Anthropic di model lain. Hanya di alamat mereka sendiri. */
    private boolean fallback() {
        return address.startsWith(CLAUDE) && model.matches("claude-(opus-5|fable-5|sonnet-5-[56]).*");
    }

    private JSONObject forClaude(String system, JSONArray tools, JSONArray messages) throws JSONException {
        JSONObject o = new JSONObject().put("model", model).put("max_tokens", ROOM).put("stream", true).put("tools", tools).put("messages", messages)
                .put("system", system);
        if (address.startsWith(CLAUDE)) o.put("cache_control", new JSONObject().put("type", "ephemeral"));
        if (fallback()) o.put("fallbacks", "default");
        return o;
    }

    private Said readClaude(BufferedReader in, Consumer<String> text) throws IOException, JSONException {
        Said said = new Said();
        Map<Integer, JSONObject> blocks = new TreeMap<>();
        Map<Integer, StringBuilder> parts = new TreeMap<>();
        boolean whole = false;
        for (String l; !whole && (l = in.readLine()) != null; ) {
            if (!l.startsWith("data:")) continue;
            JSONObject e = new JSONObject(l.substring(5));
            int i = e.optInt("index");
            switch (e.optString("type")) {
                case "content_block_start":
                    blocks.put(i, e.getJSONObject("content_block"));
                    parts.put(i, new StringBuilder());
                    break;
                case "content_block_delta": {
                    JSONObject d = e.getJSONObject("delta"), b = blocks.get(i);
                    if (b == null) throw new JSONException("blok " + i);
                    switch (d.optString("type")) {
                        case "text_delta":
                            parts.get(i).append(d.getString("text"));
                            text.accept(d.getString("text"));
                            break;
                        case "thinking_delta":
                            parts.get(i).append(d.getString("thinking"));
                            break;
                        case "signature_delta":
                            b.put("signature", d.getString("signature"));
                            break;
                        case "input_json_delta":
                            parts.get(i).append(d.getString("partial_json"));
                            break;
                        default:
                            break;
                    }
                    break;
                }
                case "message_delta":
                    said.stop = e.getJSONObject("delta").optString("stop_reason");
                    break;
                case "message_stop":
                    whole = true;
                    break;
                case "error":
                    throw new Trouble(Kata.f("Layanan model sedang bermasalah. Coba lagi. ({0})", e.getJSONObject("error").optString("type")));
                default:
                    break;
            }
        }
        if (!whole) throw new Trouble(Kata.t("Jawaban model terputus. Coba lagi."));
        for (Map.Entry<Integer, JSONObject> b : blocks.entrySet()) {
            JSONObject o = b.getValue();
            String all = parts.get(b.getKey()).toString();
            switch (o.optString("type")) {
                case "text":
                    if (all.isEmpty()) continue;  // yang kosong ditolak bila dikirim kembali
                    o.put("text", all);
                    break;
                case "thinking":
                    o.put("thinking", all);
                    break;
                case "tool_use":
                    // Yang terpotong tidak dijalankan: hanya stop_reason tool_use yang dipakai.
                    if (!all.isEmpty() && said.stop.equals("tool_use")) o.put("input", new JSONObject(all));
                    break;
                default:
                    break;
            }
            said.content.put(o);
        }
        return said;
    }

    // ---- Langganan ChatGPT ----

    private JSONObject forChatgpt(String system, JSONArray tools, JSONArray messages) throws JSONException {
        JSONArray all = new JSONArray(), list = new JSONArray();
        for (int i = 0; i < messages.length(); i++) {
            JSONObject m = messages.getJSONObject(i);
            JSONArray content = m.getJSONArray("content");
            for (int k = 0; k < content.length(); k++) {
                JSONObject b = content.getJSONObject(k);
                switch (b.getString("type")) {
                    case "text":
                        all.put(new JSONObject().put("role", m.getString("role")).put("content", b.getString("text")));
                        break;
                    case "image":
                        all.put(new JSONObject().put("role", "user").put("content", new JSONArray().put(new JSONObject().put("type", "input_image").put("image_url", "data:image/jpeg;base64," + b.getJSONObject("source").getString("data")))));
                        break;
                    case "tool_use":
                        all.put(new JSONObject().put("type", "function_call").put("call_id", b.getString("id")).put("name", b.getString("name")).put("arguments", b.getJSONObject("input").toString()));
                        break;
                    case "tool_result":
                        all.put(new JSONObject().put("type", "function_call_output").put("call_id", b.getString("tool_use_id")).put("output", b.getString("content")));
                        break;
                    default:
                        break;
                }
            }
        }
        for (int i = 0; i < tools.length(); i++) {
            JSONObject t = tools.getJSONObject(i);
            list.put(new JSONObject().put("type", "function").put("name", t.getString("name")).put("description", t.getString("description")).put("parameters", t.getJSONObject("input_schema")).put("strict", false));
        }
        return new JSONObject().put("model", model).put("instructions", system).put("input", all).put("tools", list).put("store", false).put("stream", true);
    }

    private Said readChatgpt(BufferedReader in, Consumer<String> text) throws IOException, JSONException {
        JSONArray items = new JSONArray();
        for (String l; (l = in.readLine()) != null; ) {
            if (!l.startsWith("data:")) continue;
            String s = l.substring(5).trim();
            if (s.equals("[DONE]")) break;
            JSONObject e = new JSONObject(s), r = e.optJSONObject("response");
            switch (e.optString("type")) {
                case "response.output_text.delta":
                    text.accept(e.getString("delta"));
                    break;
                case "response.output_item.done":
                    items.put(e.getJSONObject("item"));
                    break;
                case "response.incomplete": {
                    Said cut = new Said();
                    JSONObject d = r == null ? null : r.optJSONObject("incomplete_details");
                    cut.stop = d != null && d.optString("reason").equals("content_filter") ? "refusal" : "max_tokens";
                    return cut;
                }
                case "response.failed":
                case "error": {
                    JSONObject w = r == null ? e : r.optJSONObject("error");
                    if (w != null && w.optString("code").contains("usage_limit_exceeded")) throw new Trouble(LIMIT);
                    throw new Trouble(Kata.t("Layanan model sedang bermasalah. Coba lagi."));
                }
                case "response.completed": {
                    Said said = new Said();
                    said.stop = "end_turn";
                    for (int i = 0; i < items.length(); i++) {
                        JSONObject o = items.getJSONObject(i);
                        if (o.optString("type").equals("function_call")) {
                            said.stop = "tool_use";
                            String a = o.optString("arguments").trim();
                            said.content.put(new JSONObject().put("type", "tool_use").put("id", o.getString("call_id")).put("name", o.getString("name")).put("input", a.isEmpty() ? new JSONObject() : new JSONObject(a)));
                        } else if (o.optString("type").equals("message")) {
                            StringBuilder b = new StringBuilder();
                            JSONArray c = o.getJSONArray("content");
                            for (int k = 0; k < c.length(); k++) b.append(c.getJSONObject(k).optString("text"));
                            if (b.length() > 0) said.content.put(new JSONObject().put("type", "text").put("text", b.toString()));
                        }
                    }
                    return said;
                }
                default:
                    break;
            }
        }
        throw new Trouble(Kata.t("Jawaban model terputus. Coba lagi."));
    }

    // ---- Yang lain ----

    private JSONObject forOthers(String system, JSONArray tools, JSONArray messages) throws JSONException {
        JSONArray all = new JSONArray().put(new JSONObject().put("role", "system").put("content", system));
        for (int i = 0; i < messages.length(); i++) {
            JSONObject m = messages.getJSONObject(i);
            JSONArray content = m.getJSONArray("content"), calls = new JSONArray();
            StringBuilder text = new StringBuilder();
            for (int k = 0; k < content.length(); k++) {
                JSONObject b = content.getJSONObject(k);
                switch (b.getString("type")) {
                    case "text":
                        text.append(b.getString("text"));
                        break;
                    case "tool_use":
                        calls.put(new JSONObject().put("id", b.getString("id")).put("type", "function")
                                .put("function", new JSONObject().put("name", b.getString("name")).put("arguments", b.getJSONObject("input").toString())));
                        break;
                    case "tool_result":
                        all.put(new JSONObject().put("role", "tool").put("tool_call_id", b.getString("tool_use_id")).put("content", b.getString("content")));
                        break;
                    default:
                        break;
                }
            }
            if (text.length() == 0 && calls.length() == 0) continue;
            JSONObject o = new JSONObject().put("role", m.getString("role")).put("content", text.toString());
            if (calls.length() > 0) o.put("tool_calls", calls);
            all.put(o);
        }
        JSONArray list = new JSONArray();
        for (int i = 0; i < tools.length(); i++) {
            JSONObject t = tools.getJSONObject(i);
            list.put(new JSONObject().put("type", "function").put("function", new JSONObject().put("name", t.getString("name"))
                    .put("description", t.getString("description")).put("parameters", t.getJSONObject("input_schema"))));
        }
        return new JSONObject().put("model", model).put("stream", true).put("messages", all).put("tools", list);
    }

    private Said readOthers(BufferedReader in, Consumer<String> text) throws IOException, JSONException {
        StringBuilder all = new StringBuilder();
        Map<Integer, String[]> calls = new TreeMap<>();  // id, nama, isi
        String end = null;
        for (String l; (l = in.readLine()) != null; ) {
            if (!l.startsWith("data:")) continue;
            String s = l.substring(5).trim();
            if (s.equals("[DONE]")) break;
            JSONObject e = new JSONObject(s);
            if (e.optJSONObject("error") != null) throw new Trouble(Kata.t("Layanan model sedang bermasalah. Coba lagi."));
            JSONArray choices = e.optJSONArray("choices");
            JSONObject c = choices == null ? null : choices.optJSONObject(0);
            if (c == null) continue;
            if (!c.isNull("finish_reason")) end = c.optString("finish_reason");
            JSONObject d = c.optJSONObject("delta");
            if (d == null) continue;
            if (!d.isNull("content")) {
                String t = d.optString("content");
                all.append(t);
                if (!t.isEmpty()) text.accept(t);
            }
            JSONArray some = d.optJSONArray("tool_calls");
            for (int i = 0; some != null && i < some.length(); i++) {
                JSONObject t = some.getJSONObject(i), f = t.optJSONObject("function");
                String[] one = calls.computeIfAbsent(t.optInt("index", i), k -> new String[] {"", "", ""});
                if (!t.isNull("id") && !t.optString("id").isEmpty()) one[0] = t.optString("id");
                if (f == null) continue;
                if (!f.isNull("name")) one[1] += f.optString("name");
                if (!f.isNull("arguments")) one[2] += f.optString("arguments");
            }
        }
        if (end == null) throw new Trouble(Kata.t("Jawaban model terputus. Coba lagi."));
        Said said = new Said();
        if (all.length() > 0) said.content.put(new JSONObject().put("type", "text").put("text", all.toString()));
        said.stop = end.equals("length") ? "max_tokens" : end.equals("content_filter") ? "refusal" : calls.isEmpty() ? "end_turn" : "tool_use";
        if (said.stop.equals("tool_use")) for (Map.Entry<Integer, String[]> c : calls.entrySet()) {
            String[] v = c.getValue();
            said.content.put(new JSONObject().put("type", "tool_use").put("id", v[0].isEmpty() ? "alat" + System.nanoTime() + "_" + c.getKey() : v[0]).put("name", v[1])
                    .put("input", v[2].trim().isEmpty() ? new JSONObject() : new JSONObject(v[2])));
        }
        return said;
    }
}
