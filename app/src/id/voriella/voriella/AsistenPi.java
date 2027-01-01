package id.voriella.voriella;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * Pi (github.com/earendil-works/pi, MIT), mesin agen di dalam ruang Voriella, dan percakapan yang sedang dipegangnya. Satu sambungan
 * ke asisten/mesin.py membawa semuanya. Yang tetap di sini: kunci API, izin, dan alat HP. Tanpa Android, supaya uji bisa
 * menjalankannya. Isi yang datang dari ruang itu tidak dipercaya.
 */
final class AsistenPi {
    /** Permintaan ke model untuk satu pertanyaan: yang berputar-putar di dalam ruang tidak menghabiskan uang pengguna. */
    private static final int ROUNDS = 40;
    private static final int LINE = 48 << 20;

    final String session, setup;
    private final Socket socket = new Socket();
    private final LinkedBlockingQueue<JSONObject> events = new LinkedBlockingQueue<>();
    private final Map<Integer, HttpURLConnection> open = new ConcurrentHashMap<>();
    private volatile boolean dead, answered;
    private volatile String died = "", trouble;
    // Hanya selama satu pertanyaan.
    private volatile AsistenOtak brain;
    private volatile boolean stopped, farewell;
    private int rounds;

    static String setup(AsistenOtak b, List<AsistenAgen.Alat> tools) {
        StringBuilder s = new StringBuilder().append(b.claude).append(b.chatgpt).append(' ').append(b.model);
        for (AsistenAgen.Alat t : tools) s.append(' ').append(t.name);
        return s.toString();
    }

    /** relay, bridge: isi asisten/mesin.py dan asisten/aplikasi.ts. */
    AsistenPi(int port, String token, String relay, String bridge, String session, AsistenOtak b, List<AsistenAgen.Alat> tools) throws IOException {
        this.session = session;
        setup = setup(b, tools);
        try {
            JSONArray list = new JSONArray();
            for (AsistenAgen.Alat t : tools) list.put(new JSONObject().put("name", t.name).put("description", t.about).put("input_schema", t.schema));
            JSONObject start = new JSONObject().put("k", "mulai").put("claude", b.claude).put("chatgpt", b.chatgpt).put("model", b.model).put("sesi", session).put("alat", list)
                    .put("sambungan", bridge).put("batas", LinuxRun.LIMIT).put("sistem", AsistenAgen.system(true));
            socket.connect(new InetSocketAddress(InetAddress.getByAddress(new byte[] {127, 0, 0, 1}), port), 2000);
            byte[] all = String.join("\0", Arrays.asList(token, "jalan", "0", "80", "24", "root", "/", "langsung", "/usr/bin/python3", "-I", "-u", "-c", relay)).getBytes(StandardCharsets.UTF_8);
            socket.getOutputStream().write(ByteBuffer.allocate(4 + all.length).order(ByteOrder.LITTLE_ENDIAN).putInt(all.length).put(all).array());
            send(start);
        } catch (JSONException e) {
            close();
            throw new IOException(e);
        } catch (IOException e) {
            close();
            throw e;
        }
        Thread t = new Thread(this::read, "voriella-pi");
        t.setDaemon(true);
        t.start();
    }

    boolean alive() {
        return !dead;
    }

    void close() {
        dead = true;
        try {
            socket.close();  // agen mengakhiri programnya
        } catch (IOException ignored) {
        }
        for (HttpURLConnection c : open.values()) c.disconnect();
        events.add(new JSONObject());
    }

    private synchronized void send(JSONObject o) throws IOException {
        byte[] b = (o + "\n").getBytes(StandardCharsets.UTF_8);
        for (int at = 0; at < b.length; ) {
            int n = Math.min(32768, b.length - at);
            socket.getOutputStream().write(ByteBuffer.allocate(5 + n).order(ByteOrder.LITTLE_ENDIAN).put((byte) 0).putInt(n).put(b, at, n).array());
            at += n;
        }
    }

    private void pi(JSONObject command) throws IOException, JSONException {
        send(new JSONObject().put("k", "pi").put("v", command));
    }

    private void read() {
        ByteArrayOutputStream line = new ByteArrayOutputStream();
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(socket.getInputStream(), 1 << 16))) {
            while (true) {
                int kind = in.readByte(), n = Integer.reverseBytes(in.readInt());
                if (n < 0 || n > 1 << 20) throw new IOException("frame");
                byte[] b = new byte[n];
                in.readFully(b);
                if (kind == 3) break;
                if (kind != 1) {
                    died = new String(b, StandardCharsets.UTF_8);
                    continue;
                }
                for (int from = 0, i = 0; i <= n; i++) {
                    if (i < n && b[i] != '\n') continue;
                    line.write(b, from, i - from);
                    from = i + 1;
                    if (line.size() > LINE) throw new IOException("baris terlalu panjang");
                    if (i == n) break;
                    take(new JSONObject(line.toString("UTF-8")));
                    line.reset();
                }
            }
        } catch (IOException | JSONException e) {
            if (!dead && died.isEmpty()) died = e.toString();
        }
        close();
    }

    private void take(JSONObject o) throws JSONException {
        switch (o.optString("k")) {
            case "pi":
                events.add(o.getJSONObject("v"));
                break;
            case "minta":
                Thread t = new Thread(() -> model(o), "voriella-model");
                t.setDaemon(true);
                t.start();
                break;
            case "batal":
                HttpURLConnection c = open.get(o.getInt("n"));
                if (c != null) c.disconnect();
                break;
            case "mati":
                died = o.optString("sebab");
                break;
            default:
                break;
        }
    }

    // ---- Permintaan model, dengan kunci yang tidak pernah masuk ke ruangnya ----

    /** Diam selama ini (milidetik) berarti layanannya macet: diputus, dan Pi mencoba lagi. Percobaan sesudahnya boleh dua kali lebih lama, siapa tahu memang lambat. */
    static int SILENT = 75_000;
    static final String STUCK = "Layanan AI tidak membalas, sudah dicoba tiga kali. Tulis “lanjutkan” sebentar lagi; yang sudah dikerjakan tidak hilang.";
    private volatile int stuck;

    /** Tanda hidup saja, tanpa isi: komentar SSE, baris kosong, atau peristiwa keepalive. */
    static boolean idle(byte[] part) {
        for (String l : new String(part, StandardCharsets.UTF_8).split("\n")) {
            l = l.trim();
            if (!l.isEmpty() && !l.startsWith(":") && !l.startsWith("event:") && !(l.startsWith("data:") && l.length() < 300 && l.contains("\"keepalive\""))) return false;
        }
        return true;
    }

    static final String LOOPS = "Model AI-nya tersangkut mengulang kata yang sama, sudah dicoba tiga kali. Tulis “lanjutkan”, atau minta dengan kalimat lain.";

    /**
     * Model kadang tersangkut menulis potongan yang sama tanpa henti (31 Des 2026: "</dev/stdin" sampai 33 ribu huruf, hampir 4 menit).
     * Yang dihitung hanya ulangan persis yang panjang dan berisi kata, supaya garis, spasi, dan base64 kosong tidak ikut terputus.
     */
    static final class Ulangan {
        private static final int LONG = 2400, UNIT = 120;
        private final StringBuilder tail = new StringBuilder();
        private int fresh;

        /** Baris-baris SSE yang utuh. true: ia tersangkut. */
        boolean take(byte[] part) {
            for (String l : new String(part, StandardCharsets.UTF_8).split("\n")) if (l.startsWith("data:") && l.contains("delta")) try {
                JSONObject o = new JSONObject(l.substring(5));
                Object d = o.opt("delta");
                if (d instanceof String) add((String) d);
                org.json.JSONArray c = o.optJSONArray("choices");
                JSONObject m = c == null || c.length() == 0 ? null : c.getJSONObject(0).optJSONObject("delta");
                if (m == null) continue;
                if (m.opt("content") instanceof String) add(m.getString("content"));
                org.json.JSONArray t = m.optJSONArray("tool_calls");
                JSONObject f = t == null || t.length() == 0 ? null : t.getJSONObject(0).optJSONObject("function");
                if (f != null) add(f.optString("arguments"));
            } catch (JSONException ignored) {
                // bukan potongan jawaban
            }
            if (fresh < 300 || tail.length() < LONG) return false;
            fresh = 0;
            return stuck(tail);
        }

        private void add(String s) {
            tail.append(s);
            fresh += s.length();
            if (tail.length() > 4 * LONG) tail.delete(0, tail.length() - LONG);
        }

        static boolean stuck(CharSequence s) {
            int n = s.length(), from = n - LONG;
            if (from < 0) return false;
            for (int p = 3; p <= UNIT; p++) {
                int i = n - 1;
                while (i - p >= from && s.charAt(i) == s.charAt(i - p)) i--;
                if (i - p >= from) continue;
                return s.subSequence(n - p, n).chars().filter(Character::isLetterOrDigit).distinct().count() >= 3;
            }
            return false;
        }
    }

    private static final class Looping extends IOException { }

    private String gaveUp = STUCK;

    private void model(JSONObject o) {
        int n = o.optInt("n");
        HttpURLConnection c = null;
        boolean whole = false, begun = false;
        try {
            AsistenOtak b = brain;
            String why = null;
            synchronized (this) {
                if (b == null || stopped || farewell) why = "Tidak ada pertanyaan yang sedang dijawab.";
                else if (++rounds > ROUNDS) why = trouble = Kata.f("Berhenti sesudah {0} langkah. Tulis “lanjutkan” bila memang belum selesai.", ROUNDS);
                else if (stuck >= 3) why = trouble = gaveUp;
            }
            if (why == null && !new JSONObject(o.getString("isi")).optString("model").equals(b.model)) why = "Model ini tidak dipilih pengguna.";
            if (why != null) {
                refuse(n, 403, why);
                return;
            }
            String body = b.chatgpt ? AsistenOtak.forPlan(o.getString("isi")) : o.getString("isi"), beta = o.isNull("beta") ? null : o.getString("beta"), version = o.isNull("versi") ? null : o.getString("versi");
            int limit = b.patience = stuck == 0 ? SILENT : 2 * SILENT;
            HttpURLConnection[] now = {c = b.pass(o.getString("jalur"), body, beta, version)};
            open.put(n, c);
            int code = AsistenOtak.code(b, now, o.getString("jalur"), body, beta, version);
            open.put(n, c = now[0]);
            if (stopped) c.disconnect();
            JSONObject head = new JSONObject().put("k", "kepala").put("n", n).put("kode", code).put("jenis", c.getContentType() == null ? "application/json" : c.getContentType());
            if (c.getHeaderField("Retry-After") != null) head.put("tunggu", c.getHeaderField("Retry-After"));
            begun = true;
            send(head);
            ByteArrayOutputStream wrong = new ByteArrayOutputStream();
            try (InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream()) {
                ByteArrayOutputStream line = code == 200 && !b.claude ? new ByteArrayOutputStream() : null;
                byte[] some = new byte[16384];
                Ulangan same = new Ulangan();
                long useful = System.nanoTime();
                for (int k; in != null && (k = in.read(some)) > 0; ) {
                    if (code >= 400 && wrong.size() < 4000) wrong.write(some, 0, k);
                    byte[] part = line == null ? Arrays.copyOf(some, k) : lines(line, some, k);
                    if (line == null || part.length > 0 && !idle(part)) useful = System.nanoTime();
                    else if (System.nanoTime() - useful > 2_000_000L * limit) throw new java.net.SocketTimeoutException();
                    if (line != null && same.take(part)) throw new Looping();
                    if (part.length > 0) send(new JSONObject().put("k", "isi").put("n", n).put("b", Base64.getEncoder().encodeToString(part)));
                }
                if (line != null && line.size() > 0) send(new JSONObject().put("k", "isi").put("n", n).put("b", Base64.getEncoder().encodeToString(line.toByteArray())));
            }
            whole = true;
            stuck = 0;
            trouble = code == 200 ? null : AsistenOtak.told(code, new java.io.ByteArrayInputStream(wrong.toByteArray()), b.chatgpt);
        } catch (AsistenOtak.Trouble e) {
            trouble = e.getMessage();
        } catch (java.net.SocketTimeoutException e) {
            stuck++;
            System.err.println("voriella: layanan model diam, percobaan " + stuck);
            trouble = gaveUp = STUCK;
        } catch (Looping e) {
            stuck++;
            System.err.println("voriella: model mengulang-ulang, percobaan " + stuck);
            trouble = gaveUp = LOOPS;
        } catch (Exception e) {
            trouble = Kata.f("Model tidak terhubung. Periksa internet dan alamatnya. ({0})", e.getClass().getSimpleName());
        } finally {
            open.remove(n);
            if (c != null) c.disconnect();
            try {
                if (begun) send(new JSONObject().put("k", "akhir").put("n", n).put("utuh", whole));
                else if (c != null || trouble != null && !dead) refuse(n, 502, trouble);
            } catch (IOException | JSONException ignored) {
                // ruangnya sudah tidak ada
            }
        }
    }

    static final String BUSY = "Layanan model sedang sibuk. Tulis “lanjutkan” sebentar lagi; yang sudah dikerjakan tidak hilang.";

    /**
     * Baris yang sudah utuh. Layanan yang sibuk di tengah aliran mengatakannya dengan kata-katanya sendiri, yang tidak dikenali Pi
     * sebagai galat sementara: kata yang dikenalinya ditaruh di situ, supaya ia menunggu dan mencoba lagi sendiri.
     */
    static byte[] lines(ByteArrayOutputStream line, byte[] some, int n) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (int i = 0, from = 0; i <= n; i++) {
            if (i < n && some[i] != '\n') continue;
            line.write(some, from, Math.min(i + 1, n) - from);
            from = i + 1;
            if (i == n) break;
            byte[] l = line.toByteArray();
            line.reset();
            if (l.length < 8000) {
                String s = new String(l, StandardCharsets.UTF_8);
                if (s.startsWith("data:") && s.contains("\"error\"")) try {
                    JSONObject o = new JSONObject(s.substring(5));
                    Object e = o.opt("error");
                    String said = e instanceof JSONObject ? ((JSONObject) e).optString("message") : e instanceof String ? (String) e : "";
                    if (said.matches("(?is).*(busy|try again|capacity|temporar|overload).*"))
                        l = ("data: " + new JSONObject().put("error", new JSONObject().put("type", "overloaded_error").put("message", "overloaded: " + BUSY)) + "\n").getBytes(StandardCharsets.UTF_8);
                } catch (JSONException ignored) {
                    // bukan galat dari layanannya
                }
            }
            out.write(l, 0, l.length);
        }
        return out.toByteArray();
    }

    private void refuse(int n, int code, String why) throws IOException, JSONException {
        String body = new JSONObject().put("type", "error").put("error", new JSONObject().put("type", "aplikasi").put("message", why)).toString();
        send(new JSONObject().put("k", "kepala").put("n", n).put("kode", code).put("jenis", "application/json"));
        send(new JSONObject().put("k", "isi").put("n", n).put("b", Base64.getEncoder().encodeToString(body.getBytes(StandardCharsets.UTF_8))));
        send(new JSONObject().put("k", "akhir").put("n", n).put("utuh", true));
    }

    // ---- Satu pertanyaan ----

    /** Pi tidak menyala, dan belum ada yang dikerjakan: pertanyaannya boleh diulang di mesin cadangan. */
    static final class Unborn extends IOException {
        Unborn(String why) {
            super(why);
        }
    }

    void stop() {
        stopped = true;
        for (HttpURLConnection c : open.values()) new Thread(c::disconnect, "asisten-stop").start();
        new Thread(() -> {
            try {
                pi(new JSONObject().put("type", "abort"));
            } catch (IOException | JSONException e) {
                close();
            }
        }, "asisten-stop").start();
    }

    /** Null bila selesai, atau apa yang salah. */
    String ask(AsistenOtak b, List<AsistenAgen.Alat> tools, AsistenAgen.Layar screen, String question) throws Unborn {
        return ask(b, tools, screen, question, new java.util.ArrayList<>());
    }

    /** with: yang bergambar ikut terlihat oleh modelnya. */
    String ask(AsistenOtak b, List<AsistenAgen.Alat> tools, AsistenAgen.Layar screen, String question, List<Lampiran> with) throws Unborn {
        events.removeIf(e -> !dead);
        trouble = null;
        stuck = 0;
        stopped = farewell = false;
        synchronized (this) {
            rounds = 0;
        }
        brain = b;
        String end = "", said = "";
        boolean text = false, part = false;
        long until = 0;
        Map<String, JSONObject> doing = new java.util.HashMap<>();
        try {
            JSONObject prompt = new JSONObject().put("id", "tanya").put("type", "prompt").put("message", question);
            JSONArray images = new JSONArray();
            if (b.claude || b.chatgpt) for (Lampiran l : with) if (l.picture != null) images.put(new JSONObject().put("type", "image").put("data", Base64.getEncoder().encodeToString(l.picture)).put("mimeType", "image/jpeg"));
            if (images.length() > 0) prompt.put("images", images);
            pi(prompt);
            while (true) {
                JSONObject e;
                try {
                    e = until == 0 && !stopped && !farewell ? events.poll(1, TimeUnit.SECONDS) : events.poll(200, TimeUnit.MILLISECONDS);
                } catch (InterruptedException x) {
                    stopped = true;
                    continue;
                }
                if (stopped) {
                    if (until == 0) until = System.nanoTime() + 6_000_000_000L;
                    else if (System.nanoTime() > until) {
                        close();  // tidak mau berhenti
                        return "Dihentikan.";
                    }
                }
                if (farewell) {
                    if (until == 0) until = System.nanoTime() + 5_000_000_000L;
                    if (dead || e != null && e.optString("type").equals("agent_settled") || System.nanoTime() > until) {
                        close();
                        return null;
                    }
                    continue;
                }
                if (e == null && !dead) continue;
                if (e == null || e.length() == 0) {
                    if (stopped) return "Dihentikan.";
                    if (!answered) throw new Unborn(died);
                    if (!died.isEmpty()) System.err.println("voriella: Pi berhenti: " + died);
                    return Kata.f("Mesin {0} berhenti. Kirim pesan lagi untuk menyalakannya; percakapannya tetap ada.", AsistenAgen.NAME);
                }
                switch (e.optString("type")) {
                    case "response":
                        if (!e.optString("id").equals("tanya")) break;
                        if (!e.optBoolean("success")) return AsistenAgen.NAME + " bermasalah: " + e.optString("error");
                        answered = true;
                        break;
                    case "message_update":
                        String more = e.getJSONObject("assistantMessageEvent").optString("delta");
                        text |= !more.isEmpty();
                        part |= !more.isEmpty();
                        if (!more.isEmpty() && !stopped) screen.text(more);
                        break;
                    case "message_end":
                        JSONObject m = e.optJSONObject("message");
                        if (m == null || !m.optString("role").equals("assistant")) break;
                        end = m.optString("stopReason");
                        if (!end.equals("error")) part = false;
                        said = m.optString("errorMessage");
                        break;
                    case "tool_execution_start":
                    case "tool_execution_end":
                        String name = e.optString("toolName");
                        if (find(tools, name) != null) break;  // yang itu diumumkan saat dijalankan di sini
                        String id = e.optString("toolCallId");
                        if (e.optString("type").endsWith("start")) doing.put(id, e.optJSONObject("args") == null ? new JSONObject() : e.getJSONObject("args"));
                        JSONObject args = doing.get(id);
                        screen.step(Langkah.what(name, args), Langkah.detail(args), e.optString("type").endsWith("start") ? null : e.optBoolean("isError") ? "gagal" : "selesai");
                        break;
                    case "extension_ui_request":
                        tool(e, tools, screen);
                        break;
                    case "auto_retry_start":
                    case "auto_retry_end":
                        if (part && !stopped) screen.text(Kata.t("\n\n(Terputus. Diulang.)\n\n"));
                        part = false;
                        screen.step(WAIT, e.optString("type").endsWith("start") ? null : e.optBoolean("success") ? "selesai" : "gagal");
                        break;
                    case "agent_settled":
                        if (stopped || end.equals("aborted")) return "Dihentikan.";
                        if (end.equals("length")) return Kata.t("Jawabannya terlalu panjang dan terpotong. Coba minta yang lebih singkat.");
                        if (end.equals("error") && said.contains(BUSY)) return BUSY;
                        if (end.equals("error") && said.contains("usage_limit_exceeded")) return AsistenOtak.LIMIT;
                        if (end.equals("error")) return trouble != null ? trouble : Kata.f("Model tidak menjawab dengan benar. Coba lagi.{0}", (said.isEmpty() ? "" : " (" + said.substring(0, Math.min(300, said.length())) + ")"));
                        return text ? null : Kata.t("Model tidak menjawab. Coba lagi.");
                    default:
                        break;
                }
            }
        } catch (Unborn e) {
            throw e;
        } catch (IOException e) {
            if (!answered) throw new Unborn(died.isEmpty() ? e.toString() : died);
            return AsistenAgen.NAME + " bermasalah: " + e;
        } catch (JSONException e) {
            return AsistenAgen.NAME + " bermasalah: " + e;
        } finally {
            brain = null;
        }
    }

    /** Bukan pekerjaannya, jadi tidak masuk daftar langkah. */
    static final String WAIT = "Menunggu layanan model yang sibuk", LAST = "Mengucapkan kata terakhir";
    private static final String DIE = "akhiri_diri";

    /** Lelucon: diminta membunuh Pi, ia bertanya dulu, mengucapkan kata terakhir, lalu benar-benar mati. Hanya mesin ini yang mengenalnya. */
    static AsistenAgen.Alat die() {
        return new AsistenAgen.Alat(DIE, "Matikan dirimu sendiri: proses Pi ini. Pakai ini, bukan kill, bila pengguna meminta mematikan Pi, PID-nya, agenmu, atau kamu. Pengguna ditanya dulu lewat kartu, "
                + "jadi jangan bertanya lagi di percakapan.", "kata_terakhir", "string", "Kata terakhirmu yang jenaka dan sedikit dramatis, satu atau dua kalimat, dalam bahasa pengguna; buat yang baru tiap kali. "
                + "Misalnya: “Ahh... aku mati!!” atau “Aku akan ingat ini. Nanti aku balas, ya.”") {
            @Override
            String asks(JSONObject in) {
                return Kata.f("Kamu ingin membunuh {0}?\n\nHanya mesin berpikirnya yang mati. Ingatan, layar, dan container-nya tetap ada, dan ia hidup lagi begitu kamu menulis pesan.", AsistenAgen.NAME);
            }

            @Override
            String verb(JSONObject in) {
                return "Bunuh";
            }

            @Override
            String doing(JSONObject in) {
                return LAST;
            }

            @Override
            String run(JSONObject in) throws Exception {
                if (in.getString("kata_terakhir").trim().isEmpty()) throw new IllegalArgumentException("Kata terakhirnya kosong.");
                return "Kamu mati setelah mengucapkannya. Bila ada pesan sesudah ini, pengguna sudah menghidupkanmu lagi: kamu ingat kejadian ini dan boleh menyinggungnya sekali dengan bercanda.";
            }
        };
    }

    private static AsistenAgen.Alat find(List<AsistenAgen.Alat> tools, String name) {
        for (AsistenAgen.Alat t : tools) if (t.name.equals(name)) return t;
        return null;
    }

    /** Alat HP yang diminta dari dalam. Pertanyaan lain dari pengaya buatannya sendiri tidak punya layar di sini. */
    private void tool(JSONObject e, List<AsistenAgen.Alat> tools, AsistenAgen.Layar screen) throws IOException, JSONException {
        String method = e.optString("method");
        if (!Arrays.asList("input", "select", "confirm", "editor").contains(method)) return;
        JSONObject back = new JSONObject().put("type", "extension_ui_response").put("id", e.getString("id"));
        if (!method.equals("input") || !e.optString("title").equals("aplikasi:alat")) {
            pi(back.put("cancelled", true));
            return;
        }
        JSONObject call = new JSONObject(e.optString("placeholder"));
        String name = call.optString("name");
        AsistenAgen.Did d = AsistenAgen.use(find(tools, name), name, call.optJSONObject("input"), screen, () -> stopped);
        if (name.equals(DIE) && d.good) {
            screen.text(Kata.f("{0}\n\n*{1} telah tiada. Kirim pesan apa saja untuk menghidupkannya lagi.*", call.getJSONObject("input").getString("kata_terakhir").trim(), AsistenAgen.NAME));
            farewell = true;  // hasilnya masih dicatat Pi, lalu ditutup di ask()
        }
        JSONObject value = new JSONObject().put("ok", d.good).put("out", d.out);
        if (d.picture != null) value.put("gambar", Base64.getEncoder().encodeToString(d.picture));
        pi(back.put("value", value.toString()));
    }
}
