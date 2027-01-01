package id.voriella.voriella;

import com.sun.net.httpserver.HttpServer;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Function;

/** Pi yang asli, lewat agen Linux yang asli dan asisten/mesin.py, dengan model tiruan. Dijalankan uji/pi.sh. */
public final class UjiPi {
    static final List<JSONObject> asked = new CopyOnWriteArrayList<>();
    static final List<String> keys = new CopyOnWriteArrayList<>(), steps = new CopyOnWriteArrayList<>(), questions = new CopyOnWriteArrayList<>(), ran = new CopyOnWriteArrayList<>();
    static final StringBuffer shown = new StringBuffer();
    static volatile Function<JSONObject, String> reply;
    static volatile int code = 200;
    static volatile String old;  // kunci yang ditolak
    static volatile boolean yes;
    static int failed;

    static void ok(String what, boolean good) {
        System.out.println((good ? "ok    " : "GAGAL ") + what);
        if (!good) failed++;
    }

    static String ev(JSONObject o) {
        return "event: " + o.getString("type") + "\ndata: " + o + "\n\n";
    }

    static String msg(String stop, Object... blocks) {
        StringBuilder b = new StringBuilder(ev(new JSONObject("{\"type\":\"message_start\",\"message\":{\"id\":\"m\",\"type\":\"message\",\"role\":\"assistant\",\"model\":\"claude-opus-5-6\",\"content\":[],\"stop_reason\":null,\"usage\":{\"input_tokens\":1,\"output_tokens\":1}}}")));
        for (int i = 0; i < blocks.length; i++) {
            boolean text = blocks[i] instanceof String;
            JSONObject c = text ? new JSONObject().put("type", "text").put("text", "") : new JSONObject().put("type", "tool_use").put("id", "t" + System.nanoTime()).put("name", ((JSONObject) blocks[i]).getString("n")).put("input", new JSONObject());
            b.append(ev(new JSONObject().put("type", "content_block_start").put("index", i).put("content_block", c)));
            b.append(ev(new JSONObject().put("type", "content_block_delta").put("index", i).put("delta", text ? new JSONObject().put("type", "text_delta").put("text", blocks[i])
                    : new JSONObject().put("type", "input_json_delta").put("partial_json", ((JSONObject) blocks[i]).getJSONObject("i").toString()))));
            b.append(ev(new JSONObject().put("type", "content_block_stop").put("index", i)));
        }
        return b + ev(new JSONObject().put("type", "message_delta").put("delta", new JSONObject().put("stop_reason", stop)).put("usage", new JSONObject().put("output_tokens", 5))) + ev(new JSONObject().put("type", "message_stop"));
    }

    static JSONObject call(String name, String... in) {
        JSONObject i = new JSONObject();
        for (int k = 0; k < in.length; k += 2) i.put(in[k], in[k + 1]);
        return new JSONObject().put("n", name).put("i", i);
    }

    static String last(JSONObject r) {
        // Pi menambahkan pesan sistem kecil di belakangnya.
        JSONArray m = r.getJSONArray("messages");
        int i = m.length() - 1;
        while (i > 0 && m.getJSONObject(i).getString("role").equals("system")) i--;
        return m.get(i).toString();
    }

    static final AsistenAgen.Layar SCREEN = new AsistenAgen.Layar() {
        public void text(String more) { shown.append(more); }
        public void step(String what, String outcome) { steps.add(what + ":" + outcome); }
        public boolean allow(String what) { questions.add(what); return yes; }
    };

    static final String JPEG = "/9j/4AAQSkZJRgABAQAAAQABAAD/2wBDABsSFBcUERsXFhceHBsgKEIrKCUlKFE6PTBCYFVlZF9VXVtqeJmBanGQc1tdhbWGkJ6jq62rZ4C8ybqmx5moq6T/2wBDARweHigjKE4rK06kbl1upKSkpKSkpKSkpKSkpKSkpKSkpKSkpKSkpKSkpKSkpKSkpKSkpKSkpKSkpKSkpKSkpKT/wAARCAAIAAgDASIAAhEBAxEB/8QAHwAAAQUBAQEBAQEAAAAAAAAAAAECAwQFBgcICQoL/8QAtRAAAgEDAwIEAwUFBAQAAAF9AQIDAAQRBRIhMUEGE1FhByJxFDKBkaEII0KxwRVS0fAkM2JyggkKFhcYGRolJicoKSo0NTY3ODk6Q0RFRkdISUpTVFVWV1hZWmNkZWZnaGlqc3R1dnd4eXqDhIWGh4iJipKTlJWWl5iZmqKjpKWmp6ipqrKztLW2t7i5usLDxMXGx8jJytLT1NXW19jZ2uHi4+Tl5ufo6erx8vP09fb3+Pn6/8QAHwEAAwEBAQEBAQEBAQAAAAAAAAECAwQFBgcICQoL/8QAtREAAgECBAQDBAcFBAQAAQJ3AAECAxEEBSExBhJBUQdhcRMiMoEIFEKRobHBCSMzUvAVYnLRChYkNOEl8RcYGRomJygpKjU2Nzg5OkNERUZHSElKU1RVVldYWVpjZGVmZ2hpanN0dXZ3eHl6goOEhYaHiImKkpOUlZaXmJmaoqOkpaanqKmqsrO0tba3uLm6wsPExcbHyMnK0tPU1dbX2Nna4uPk5ebn6Onq8vP09fb3+Pn6/9oADAMBAAIRAxEAPwCnRRRQeuf/2Q==";
    static String relay, bridge, half = ": ping\n\n";
    static volatile int hang;
    static volatile boolean ping;

    static AsistenPi pi(String session, AsistenOtak b, List<AsistenAgen.Alat> tools) throws Exception {
        return new AsistenPi(Integer.parseInt(System.getenv("LINUX_PORT")), "uji", relay, bridge, session, b, tools);
    }

    static String sh(String line) throws Exception {
        return LinuxRun.run(Integer.parseInt(System.getenv("LINUX_PORT")), "uji", line, "/", 20, null, () -> true).out;
    }

    static volatile String space;

    public static void main(String[] a) throws Exception {
        relay = new String(Files.readAllBytes(Paths.get("asisten/mesin.py")), StandardCharsets.UTF_8).replace("\"baseDelayMs\": 3000", "\"baseDelayMs\": 50");
        bridge = new String(Files.readAllBytes(Paths.get("asisten/aplikasi.ts")), StandardCharsets.UTF_8);
        HttpServer s = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        s.setExecutor(java.util.concurrent.Executors.newCachedThreadPool());
        s.createContext("/", x -> {
            JSONObject r = new JSONObject(new String(x.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            asked.add(r);
            keys.add(x.getRequestURI().getPath() + " " + x.getRequestHeaders().getFirst("x-api-key") + " " + x.getRequestHeaders().getFirst("Authorization") + " " + x.getRequestHeaders().getFirst("anthropic-beta"));
            space = x.getRequestHeaders().getFirst("anthropic-workspace-id");
            int c = old != null && old.equals(x.getRequestHeaders().getFirst("Authorization")) ? 401 : code;
            byte[] b = (c == 200 ? reply.apply(r) : "{\"type\":\"error\",\"error\":{\"type\":\"authentication_error\",\"message\":\"invalid x-api-key\"}}").getBytes(StandardCharsets.UTF_8);
            x.getResponseHeaders().set("Content-Type", c == 200 ? "text/event-stream" : "application/json");
            x.sendResponseHeaders(c, 0);
            int how = hang > 0 ? hang-- : 0;
            try (OutputStream o = x.getResponseBody()) {
                if (how > 0) {
                    o.write(half.getBytes(StandardCharsets.UTF_8));
                    o.flush();
                    for (int i = 0; i < 100; i++) {
                        Thread.sleep(100);
                        if (ping) o.write(": ping\n\n".getBytes());
                        o.flush();
                    }
                    return;
                }
                o.write(b);
            } catch (InterruptedException e) { /* selesai */ }
        });
        s.start();
        String at = "http://127.0.0.1:" + s.getAddress().getPort();
        AsistenOtak claude = new AsistenOtak(true, at, "KUNCI-RAHASIA", "claude-opus-5-6");
        claude.workspace = "wrkspc_01Uji";
        List<AsistenAgen.Alat> tools = new ArrayList<>();
        tools.add(new AsistenAgen.Alat("buka_aplikasi", "Buka aplikasi", "nama", "string", "Namanya") {
            String doing(JSONObject in) { return "Membuka " + in.optString("nama"); }
            String run(JSONObject in) { ran.add(in.getString("nama")); return "terbuka é"; }
        });
        tools.add(new AsistenAgen.Alat("hapus", "Hapus container", "nama", "string", "Namanya") {
            String asks(JSONObject in) { return "Hapus " + in.optString("nama") + "?"; }
            String doing(JSONObject in) { return "Menghapus"; }
            String run(JSONObject in) { ran.add("HAPUS"); return "terhapus"; }
        });
        tools.add(new AsistenAgen.Alat("layar_tulis", "Buat layar", "nama", "string", "", "judul", "string", "", "?komponen", "array", "", "?data", "object", "", "?segar", "array", "") {
            String doing(JSONObject in) { return "Membuat layar"; }
            String run(JSONObject in) { ran.add(in.toString()); return "tersimpan"; }
        });
        sh("mkdir -p /voriella/skill/cuaca && printf -- '---\\nname: cuaca\\ndescription: Memeriksa cuaca kota.\\n---\\nPENANDA-ISI\\n' > /voriella/skill/cuaca/SKILL.md");

        AsistenPi p = pi("layar-1", claude, tools);
        long t = System.nanoTime();
        reply = r -> last(r).contains("terbuka") ? msg("end_turn", "Sudah kubuka. ", "Ya é") : msg("tool_use", "Sebentar. ", call("buka_aplikasi", "nama", "Kamera"));
        String w = p.ask(claude, tools, SCREEN, "Waktu sekarang: x\n\nbuka kamera");
        System.out.println("      nyala + tanya + alat: " + (System.nanoTime() - t) / 1000000 + " ms");
        ok("bertanya, memakai alat HP, menjawab: " + w, w == null && ran.equals(List.of("Kamera")) && shown.toString().contains("Sudah kubuka. Ya é") && steps.contains("Membuka Kamera:selesai"));
        JSONObject first = asked.get(0);
        ok("kunci ditambahkan aplikasi", keys.get(0).startsWith("/v1/messages KUNCI-RAHASIA"));
        ok("ID workspace ditambahkan aplikasi", "wrkspc_01Uji".equals(space));
        ok("kunci tidak ada di ruangnya", sh("cat /proc/[0-9]*/environ /proc/[0-9]*/cmdline 2>/dev/null | tr '\\0' ' ' | grep -c KUNCI-RAHASI[A]; grep -rl KUNCI-RAHASI[A] /voriella /run 2>/dev/null | wc -l").trim().equals("0\n0"));
        String system = first.get("system").toString();
        ok("petunjuk Voriella dan daftar skill, tanpa isinya", system.contains("Voriella") && system.contains("cuaca") && !system.contains("PENANDA-ISI"));
        Set<String> names = new TreeSet<>();
        for (Object o : first.getJSONArray("tools")) names.add(((JSONObject) o).optString("name"));
        ok("alat: " + names, names.containsAll(List.of("bash", "read", "write", "edit", "buka_aplikasi", "hapus")));
        System.out.println("      model lain bila ditolak: " + first.opt("fallbacks") + ", " + keys.get(0) + ", effort " + first.opt("output_config") + ", permintaan " + first.toString().length() + " huruf");

        System.out.println("      pesan: " + asked.get(asked.size() - 1).getJSONArray("messages").toString().replaceAll("(.{1500}).*", "$1"));
        ran.clear();
        // Layar dikirim sebagai daftar dan objek bersarang, lewat pemeriksa isian Pi juga.
        JSONObject layar = new JSONObject(new String(java.nio.file.Files.readAllBytes(java.nio.file.Path.of("uji/layar-contoh.json")), StandardCharsets.UTF_8)).put("nama", "belanja").put("judul", "Belanja");
        reply = r -> last(r).contains("tool_result") ? msg("end_turn", "Jadi.") : msg("tool_use", new JSONObject().put("n", "layar_tulis").put("i", layar));
        w = p.ask(claude, tools, SCREEN, "buat layar");
        ok("rancangan layar sampai utuh", w == null && ran.size() == 1 && new JSONObject(ran.get(0)).similar(layar));
        ran.clear(); yes = false;
        reply = r -> last(r).contains("tool_result") ? msg("end_turn", "Baik.") : msg("tool_use", call("hapus", "nama", "db"));
        w = p.ask(claude, tools, SCREEN, "hapus db");
        ok("ditolak pengguna: tidak dijalankan", w == null && ran.isEmpty() && questions.equals(List.of("Hapus db?")) && last(asked.get(asked.size() - 1)).contains("menolak"));
        ok("percakapan berlanjut", asked.get(asked.size() - 1).toString().contains("buka kamera"));
        yes = true;
        w = p.ask(claude, tools, SCREEN, "hapus db");
        ok("diizinkan: dijalankan", w == null && ran.equals(List.of("HAPUS")));
        ran.clear(); questions.clear();
        reply = r -> last(r).contains("tool_result") ? msg("end_turn", "Baik.") : msg("tool_use", call("hapus", "nama", "db", "paksa", "ya"));
        p.ask(claude, tools, SCREEN, "x");
        ok("isian asing ditolak sebelum ditanyakan", ran.isEmpty() && questions.isEmpty());

        steps.clear();
        reply = r -> last(r).contains("tool_result") ? msg("end_turn", "Baik.") : msg("tool_use", call("bash", "command", "# Mencatat angka\nwhoami; echo $((6*7)) > /voriella/ingatan.md; ulimit -v"));
        w = p.ask(claude, tools, SCREEN, "catat");
        ok("bekerja di ruangnya sendiri, dengan batas memori", w == null && sh("cat /voriella/ingatan.md").trim().equals("42") && last(asked.get(asked.size() - 1)).contains("1500000") && steps.contains("Mencatat angka:null") && steps.contains("Mencatat angka:selesai"));

        steps.clear();
        reply = r -> last(r).contains("tool_result") ? msg("end_turn", "Baik.") : msg("tool_use", call("read", "path", "/voriella"));
        w = p.ask(claude, tools, SCREEN, "folder");
        String dir = last(asked.get(asked.size() - 1));
        ok("membaca folder: daftar isinya " + steps, w == null && dir.contains("ingatan.md") && dir.contains("skill/") && !dir.contains("EISDIR") && steps.contains("Membaca voriella:selesai"));
        steps.clear();
        reply = r -> last(r).contains("tool_result") ? msg("end_turn", "Baik.") : msg("tool_use", call("read", "path", "/voriella/tidak-ada"));
        p.ask(claude, tools, SCREEN, "tidak ada");
        ok("berkas yang tidak ada tetap gagal", steps.contains("Membaca tidak-ada:gagal"));
        boolean named = true;
        for (Object o : first.getJSONArray("tools")) if (((JSONObject) o).optString("name").equals("hapus")) named = ((JSONObject) o).getJSONObject("input_schema").getJSONObject("properties").getJSONObject("alat").getString("description").contains("hapus: Hapus container");
        ok("nama alat ada di penjelasannya", named);
        ran.clear();
        reply = r -> last(r).contains("tool_result") ? msg("end_turn", "Baik.") : msg("tool_use", call("buka_aplikasi", "nama", "Jam", "alat", "buka_aplikasi"));
        w = p.ask(claude, tools, SCREEN, "jam");
        ok("keterangan yang ikut diisi tidak mengganggu", w == null && ran.equals(List.of("Jam")));

        sh("printf '#!/bin/sh\\necho batas $(ulimit -v) $1\\n' > /usr/bin/docker; chmod 755 /usr/bin/docker");
        reply = r -> last(r).contains("tool_result") ? msg("end_turn", "Baik.") : msg("tool_use", call("bash", "command", "docker \"a b\"; ulimit -v"));
        w = p.ask(claude, tools, SCREEN, "docker");
        String docker = last(asked.get(asked.size() - 1));
        ok("docker bebas dari batas memori, yang lain tidak: " + docker, docker.contains("batas unlimited a b") && docker.contains("1500000"));

        reply = r -> last(r).contains("tool_result") ? msg("end_turn", "Baik.") : msg("tool_use", call("bash", "command", "sleep 30"));
        Thread me = Thread.currentThread();
        AsistenPi q = p;
        new Thread(() -> { try { Thread.sleep(1500); } catch (InterruptedException e) { } q.stop(); me.interrupt(); }).start();
        t = System.nanoTime();
        w = p.ask(claude, tools, SCREEN, "tidur");
        ok("dihentikan: " + w, "Dihentikan.".equals(w) && System.nanoTime() - t < 9e9);
        reply = r -> msg("end_turn", "Masih di sini.");
        if (!p.alive()) p = pi("layar-1", claude, tools);
        w = p.ask(claude, tools, SCREEN, "masih?");
        ok("sesudah dihentikan, bisa dilanjutkan: " + w, w == null);

        tools.add(AsistenPi.die());
        p.close(); p = pi("layar-6", claude, tools);
        questions.clear(); shown.setLength(0); yes = false;
        reply = r -> last(r).contains("tool_result") ? msg("end_turn", "Fiuh.") : msg("tool_use", call("akhiri_diri", "kata_terakhir", "Ahh... aku mati!!"));
        w = p.ask(claude, tools, SCREEN, "kill pi");
        ok("bunuh diri tidak jadi: " + shown, w == null && p.alive() && shown.toString().equals("Fiuh.") && questions.get(0).startsWith("Kamu ingin membunuh Voriella?"));
        yes = true; shown.setLength(0);
        int many = asked.size();
        w = p.ask(claude, tools, SCREEN, "kill pi, sungguh");
        Thread.sleep(1500);
        ok("mati sesudah kata terakhir: " + w, w == null && !p.alive() && shown.toString().startsWith("Ahh... aku mati!!") && asked.size() == many + 1 && sh("ps ax -o args= | grep -c '^/opt/pi/p[i]'").trim().equals("0"));
        p = pi("layar-6", claude, tools);
        reply = r -> msg("end_turn", "Aku kembali.");
        w = p.ask(claude, tools, SCREEN, "halo");
        ok("dihidupkan lagi, dan ingat: " + w, w == null && asked.get(asked.size() - 1).toString().contains("Kamu mati setelah mengucapkannya"));
        String pid = sh("pgrep -f '^/opt/pi/pi' | head -1").trim();
        reply = r -> msg("tool_use", call("bash", "command", "kill " + pid + "; sleep 5"));
        w = p.ask(claude, tools, SCREEN, "x");
        ok("terbunuh dengan kill: " + w, w != null && w.startsWith("Mesin Voriella berhenti. Kirim pesan lagi"));
        p = pi("layar-1", claude, tools);
        reply = r -> msg("end_turn", "Siap.");
        p.ask(claude, tools, SCREEN, "siap?");  // sampai menjawab: alamatnya baru ditulis saat menyala

        int before = asked.size();
        String port = sh("python3 -c \"import json;print(json.load(open('/voriella/pi/models.json'))['providers']['anthropic']['baseUrl'])\"").trim();
        String out = sh("curl -s -m 5 -d '{\"model\":\"claude-opus-5-6\"}' " + port + "/v1/messages");
        ok("di luar pertanyaan, ruangnya tidak bisa memakai model", out.contains("Tidak ada pertanyaan") && asked.size() == before);
        reply = r -> msg("tool_use", call("bash", "command", "curl -s -m 5 -d '{\"model\":\"claude-fable-5\"}' " + port + "/v1/messages; curl -s -m 5 -d '{\"model\":\"claude-opus-5-6\"}' " + port + "/v1/files"));
        t = System.nanoTime();
        w = p.ask(claude, tools, SCREEN, "berputar terus");
        ok("model lain dan jalur lain ditolak", last(asked.get(asked.size() - 1)).contains("tidak dipilih") && last(asked.get(asked.size() - 1)).contains("tidak dikenal"));
        ok("berhenti sesudah batas langkah: " + w + " (" + (asked.size() - before) + ")", w != null && w.startsWith("Berhenti sesudah 40") && asked.size() - before <= 40);

        code = 401;
        w = p.ask(claude, tools, SCREEN, "x");
        ok("kunci salah: " + w, w != null && w.startsWith("Kunci API ditolak"));
        code = 200;
        p.close();
        Thread.sleep(1500);
        ok("ditutup: prosesnya habis", sh("ps ax -o args= 2>/dev/null | grep -c '^/opt/pi/p[i]'").trim().equals("0"));

        reply = r -> msg("end_turn", "Ingat.");
        p = pi("layar-1", claude, tools);
        w = p.ask(claude, tools, SCREEN, "ingat?");
        ok("sesudah padam, percakapannya kembali", w == null && asked.get(asked.size() - 1).toString().contains("buka kamera"));
        p.close();
        p = pi("layar-2", claude, tools);
        w = p.ask(claude, tools, SCREEN, "baru");
        ok("percakapan baru kosong", w == null && !asked.get(asked.size() - 1).toString().contains("buka kamera"));
        p.close();

        AsistenOtak other = new AsistenOtak(false, at + "/v1", "KUNCI-LAIN", "qwen-x");
        ran.clear();
        reply = r -> {
            boolean end = r.getJSONArray("messages").toString().contains("terbuka é");
            JSONObject d = end ? new JSONObject().put("role", "assistant").put("content", "Selesai lain")
                    : new JSONObject().put("role", "assistant").put("tool_calls", new JSONArray().put(new JSONObject().put("index", 0).put("id", "c1").put("type", "function").put("function", new JSONObject().put("name", "buka_aplikasi").put("arguments", "{\"nama\":\"Peta\"}"))));
            return "data: " + new JSONObject().put("id", "c").put("object", "chat.completion.chunk").put("model", "qwen-x").put("choices", new JSONArray().put(new JSONObject().put("index", 0).put("delta", d).put("finish_reason", JSONObject.NULL)))
                    + "\n\ndata: " + new JSONObject().put("id", "c").put("object", "chat.completion.chunk").put("model", "qwen-x").put("choices", new JSONArray().put(new JSONObject().put("index", 0).put("delta", new JSONObject()).put("finish_reason", end ? "stop" : "tool_calls"))) + "\n\ndata: [DONE]\n\n";
        };
        shown.setLength(0);
        p = pi("layar-3", other, tools);
        w = p.ask(other, tools, SCREEN, "buka peta");
        ok("layanan bentuk OpenAI: " + w, w == null && ran.equals(List.of("Peta")) && shown.toString().contains("Selesai lain") && keys.get(keys.size() - 1).startsWith("/v1/chat/completions null Bearer KUNCI-LAIN"));
        p.close();

        // Langganan ChatGPT: token pertama ditolak, yang berikutnya dipakai.
        List<String> refused = new ArrayList<>();
        AsistenOtak plan = new AsistenOtak(old -> { refused.add(String.valueOf(old)); return old == null ? "LAMA" : "BARU"; }, at + "/v1", "gpt-uji-baru");
        ran.clear(); shown.setLength(0);
        Function<JSONObject, String> others = reply;
        int[] need = {1};
        reply = r -> {
            int had = r.getJSONArray("input").toString().split("function_call_output", -1).length - 1;
            boolean end = had >= need[0];
            JSONObject item = end ? new JSONObject().put("type", "message").put("id", "m1").put("role", "assistant").put("status", "completed").put("content", new JSONArray().put(new JSONObject().put("type", "output_text").put("text", "Selesai GPT").put("annotations", new JSONArray())))
                    : new JSONObject().put("type", "function_call").put("id", "f" + had).put("call_id", "c" + had).put("name", need[0] == 1 ? "buka_aplikasi" : "lihat").put("arguments", need[0] == 1 ? "{\"nama\":\"Galeri\"}" : "{}").put("status", "completed");
            JSONObject begun = end ? new JSONObject(item.toString()).put("content", new JSONArray()) : new JSONObject(item.toString()).put("arguments", "");
            StringBuilder b = new StringBuilder(ev(new JSONObject().put("type", "response.created").put("response", new JSONObject().put("id", "r1").put("error", JSONObject.NULL))));
            b.append(ev(new JSONObject().put("type", "response.output_item.added").put("output_index", 0).put("item", begun)));
            if (end) b.append(ev(new JSONObject().put("type", "response.content_part.added").put("output_index", 0).put("content_index", 0).put("item_id", "m1").put("part", new JSONObject().put("type", "output_text").put("text", "").put("annotations", new JSONArray()))))
                    .append(ev(new JSONObject().put("type", "response.output_text.delta").put("output_index", 0).put("content_index", 0).put("item_id", "m1").put("delta", "Selesai GPT")));
            return b.append(ev(new JSONObject().put("type", "response.output_item.done").put("output_index", 0).put("item", item)))
                    .append(ev(new JSONObject().put("type", "response.completed").put("response", new JSONObject().put("id", "r1").put("status", "completed").put("output", new JSONArray().put(item)).put("usage", new JSONObject().put("input_tokens", 1).put("output_tokens", 1).put("total_tokens", 2))))).toString();
        };
        p = pi("layar-7", plan, tools);
        old = "Bearer LAMA";
        w = p.ask(plan, tools, SCREEN, "buka galeri");
        old = null;
        JSONObject sent = asked.get(asked.size() - 1);
        ok("langganan ChatGPT: " + w + ", token " + refused, w == null && ran.equals(List.of("Galeri")) && shown.toString().contains("Selesai GPT") && keys.get(keys.size() - 1).startsWith("/v1/responses null Bearer BARU"));
        ok("isian langganan: " + sent.opt("reasoning") + " " + sent.keySet(), !sent.getBoolean("store") && sent.getBoolean("stream") && !sent.has("max_output_tokens") && !sent.has("prompt_cache_retention") && sent.getString("model").equals("gpt-uji-baru"));
        ok("token tidak ada di ruangnya", sh("cat /proc/[0-9]*/environ /proc/[0-9]*/cmdline 2>/dev/null | tr '\\0' ' ' | grep -c 'BAR[U]'; grep -rlw BAR[U] /voriella /run 2>/dev/null | wc -l").trim().equals("0\n0"));
        p.close();
        p = pi("layar-71", plan, tools);
        need[0] = 0;
        Lampiran photo = new Lampiran("a.jpg", "image/jpeg", 9, null, java.util.Base64.getDecoder().decode(JPEG), null);
        w = p.ask(plan, tools, SCREEN, "ini apa?", List.of(photo));
        String sees = asked.get(asked.size() - 1).getJSONArray("input").toString();
        ok("foto pengguna sampai ke model: " + w, w == null && sees.split("input_image", -1).length == 2 && sees.contains("ini apa?") && sees.replace("\\/", "/").contains("data:image/jpeg;base64,"));
        for (int i = 0; i < 4; i++) w = p.ask(plan, tools, SCREEN, "lagi " + i, List.of(photo));
        sees = asked.get(asked.size() - 1).getJSONArray("input").toString();
        ok("foto lama pengguna tidak dikirim ulang: " + w, w == null && sees.split("input_image", -1).length == 4 && sees.split("gambar lama dari pengguna", -1).length == 3);
        // Gambar dari alat sampai ke model, dan hanya tiga yang terbaru.
        need[0] = 6;
        int[] shots = {0};
        List<AsistenAgen.Alat> eyes = new ArrayList<>(tools);
        eyes.add(new AsistenAgen.Alat("lihat", "Lihat gambar") {
            String doing(JSONObject in) { return "Melihat"; }
            String run(JSONObject in) throws Exception {
                byte[] big = new byte[90000];
                System.arraycopy(java.util.Base64.getDecoder().decode(JPEG), 0, big, 0, java.util.Base64.getDecoder().decode(JPEG).length);
                big[big.length - 1] = (byte) ++shots[0];
                picture = big;
                return "terlampir";
            }
        });
        p.close();
        p = pi("layar-8", plan, eyes);
        w = p.ask(plan, eyes, SCREEN, "lihat");
        String seen = asked.get(asked.size() - 1).getJSONArray("input").toString();
        int sent6 = seen.split("input_image", -1).length - 1;
        ok("gambar alat sampai ke model: " + w + ", " + shots[0] + " diambil, " + sent6 + " dikirim, " + seen.length() + " huruf", w == null && shots[0] == 6 && sent6 == 3 && seen.contains("data:image/jpeg;base64,") && seen.split("gambar lama", -1).length == 4);
        p.close();
        reply = others;

        Function<JSONObject, String> fine = reply;
        int[] busy = {2};
        String no = ": waiting for the model\n\n: ping\n\ndata: {\"error\":{\"message\":\"The service is busy right now. Please try again in a moment. Passes from $5 raise your limits.\"}}\n\n";
        reply = r -> busy[0]-- > 0 ? no : fine.apply(r);
        ran.clear(); steps.clear();
        p = pi("layar-5", other, tools);
        w = p.ask(other, tools, SCREEN, "buka peta");
        ok("layanan sibuk: dicoba lagi sendiri: " + w + " " + steps, w == null && ran.equals(List.of("Peta")) && steps.contains("Menunggu layanan model yang sibuk:selesai"));
        busy[0] = 1000;
        w = p.ask(other, tools, SCREEN, "x");
        ok("sibuk terus: menyerah dengan jelas: " + w, w != null && w.startsWith("Layanan model sedang sibuk") && busy[0] == 993);
        p.close();

        // Layanan yang menerima permintaan lalu diam.
        AsistenPi.SILENT = 1000;
        reply = fine;
        for (int kind = 0; kind < 3; kind++) {
            ping = kind == 1;
            half = kind < 2 ? ": ping\n\n" : "data: {\"id\":\"c\",\"object\":\"chat.completion.chunk\",\"model\":\"qwen-x\",\"choices\":[{\"index\":0,\"delta\":{\"role\":\"assistant\",\"content\":\"Separuh\"},\"finish_reason\":null}]}\n\n";
            hang = 2; ran.clear(); steps.clear(); shown.setLength(0);
            p = pi("layar-8" + kind, other, tools);
            w = p.ask(other, tools, SCREEN, "buka peta");
            ok("macet " + kind + ": dicoba lagi sendiri: " + w + " " + steps + " " + shown.toString().replace("\n", "/"), w == null && ran.equals(List.of("Peta")) && steps.contains("Menunggu layanan model yang sibuk:selesai") && shown.toString().contains("Diulang") == (kind == 2));
            p.close();
        }
        // Model yang tersangkut mengulang kata yang sama.
        AsistenPi.SILENT = 20_000;
        StringBuilder same = new StringBuilder();
        for (int i = 0; i < 500; i++) same.append("data: {\"id\":\"c\",\"object\":\"chat.completion.chunk\",\"model\":\"qwen-x\",\"choices\":[{\"index\":0,\"delta\":{\"role\":\"assistant\",\"content\":\"</dev/stdin \"},\"finish_reason\":null}]}\n\n");
        ping = false; half = same.toString(); hang = 1; ran.clear(); steps.clear(); shown.setLength(0);
        p = pi("layar-88", other, tools);
        long began = System.nanoTime();
        w = p.ask(other, tools, SCREEN, "buka peta");
        ok("mengulang-ulang: diputus dan dicoba lagi: " + w + " " + steps, w == null && ran.equals(List.of("Peta")) && System.nanoTime() - began < 15_000_000_000L);
        p.close();
        AsistenPi.SILENT = 1000; half = ": ping\n\n";
        hang = 1000;
        p = pi("layar-89", other, tools);
        before = asked.size();
        w = p.ask(other, tools, SCREEN, "x");
        ok("macet terus: menyerah dengan jelas (" + (asked.size() - before) + "): " + w, AsistenPi.STUCK.equals(w) && asked.size() - before == 3);
        hang = 0; ran.clear();
        w = p.ask(other, tools, SCREEN, "buka peta");
        ok("sesudah itu bisa dilanjutkan: " + w, w == null && ran.equals(List.of("Peta")));
        p.close();
        AsistenPi.SILENT = 75_000;

        sh("mv /opt/pi/pi /opt/pi/x");
        try {
            pi("layar-4", claude, tools).ask(claude, tools, SCREEN, "x");
            ok("Pi tidak ada: mesin cadangan", false);
        } catch (AsistenPi.Unborn e) {
            ok("Pi tidak ada: mesin cadangan", true);
        }
        System.out.println(failed == 0 ? "SEMUA LULUS" : failed + " GAGAL");
        System.exit(failed);
    }
}
