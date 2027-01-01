"""Penghubung aplikasi dan Pi, di dalam ruang Voriella (gVisor). Dijalankan aplikasi lewat agen Linux; satu objek JSON per baris.

Aplikasi -> sini: {"k":"mulai",...} sekali, lalu {"k":"pi","v":perintah RPC Pi} dan jawaban model: {"k":"kepala"|"isi"|"akhir","n":nomor,...}
Sini -> aplikasi: {"k":"pi","v":catatan RPC Pi}, {"k":"minta","n":nomor,"jalur","beta","versi","isi"}, {"k":"batal","n":nomor}, {"k":"mati","sebab"}

Pi menyangka modelnya ada di 127.0.0.1 di ruang ini. Permintaannya dibawa keluar oleh sambungan ini juga, dan kunci API ditambahkan
aplikasi: di ruang ini kuncinya tidak pernah ada, dan ruang yang internetnya dimatikan tetap bisa berpikir.
"""
import base64, collections, json, os, queue, subprocess, sys, threading
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

RUMAH = os.environ.get("VORIELLA", "/voriella")
PI = os.environ.get("PI", "/opt/pi/pi")
masuk, keluar = sys.stdin.buffer, sys.stdout.buffer
kunci = threading.Lock()
menunggu = {}
nomor = 0


def kirim(o):
    b = json.dumps(o).encode() + b"\n"  # ASCII: tidak ada pemisah baris Unicode di dalamnya
    with kunci:
        keluar.write(b)
        keluar.flush()


class Model(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"

    def log_message(self, *a):
        pass

    def do_POST(self):
        global nomor
        isi = self.rfile.read(int(self.headers.get("Content-Length") or 0)).decode()
        q = queue.Queue()
        with kunci:
            nomor += 1
            n = nomor
            menunggu[n] = q
        kirim({"k": "minta", "n": n, "jalur": self.path.split("?")[0], "beta": self.headers.get("anthropic-beta"), "versi": self.headers.get("anthropic-version"), "isi": isi})
        try:
            o = q.get()
            self.send_response(o["kode"])
            self.send_header("Content-Type", o["jenis"])
            if o.get("tunggu"):
                self.send_header("Retry-After", o["tunggu"])
            self.send_header("Transfer-Encoding", "chunked")
            self.end_headers()
            while (o := q.get())["k"] == "isi":
                b = base64.b64decode(o["b"])
                self.wfile.write(b"%x\r\n%s\r\n" % (len(b), b))
                self.wfile.flush()
            if o.get("utuh"):
                self.wfile.write(b"0\r\n\r\n")
            else:
                self.close_connection = True  # terputus di tengah: Pi harus tahu
        except OSError:
            self.close_connection = True
            kirim({"k": "batal", "n": n})
        finally:
            menunggu.pop(n, None)


def tulis(jalan, isi):
    os.makedirs(os.path.dirname(jalan), exist_ok=True)
    with open(jalan + ".baru", "w") as f:
        f.write(isi)
    os.replace(jalan + ".baru", jalan)


def siapkan(m, port):
    """Milik aplikasi ditulis ulang tiap kali; setelan lain di RUMAH/pi, juga mcp.json dan extensions/, milik Voriella."""
    pi = RUMAH + "/pi"
    alamat = "http://127.0.0.1:%d" % port
    if m["claude"]:
        # Hanya alamatnya yang diganti: yang diketahui Pi tentang model Claude tetap berlaku.
        penyedia = {"anthropic": {"baseUrl": alamat, "apiKey": "di-aplikasi"}}
        if not m["model"].startswith("claude-"):
            penyedia["anthropic"]["models"] = [{"id": m["model"]}]
    elif m.get("chatgpt"):
        # Langganan ChatGPT: Responses API. Isian yang tidak diterima jalur itu tidak dikirim (AsistenOtak.forPlan membuang sisanya).
        penyedia = {"openai": {"baseUrl": alamat + "/v1", "api": "openai-responses", "apiKey": "di-aplikasi", "models": [
            {"id": m["model"], "input": ["text", "image"], "reasoning": True, "contextWindow": 200000, "maxTokens": 32000, "compat": {"supportsMaxOutputTokens": False, "supportsLongCacheRetention": False}}]}}
    else:
        penyedia = {"aplikasi": {"baseUrl": alamat + "/v1", "api": "openai-completions", "apiKey": "di-aplikasi", "models": [{"id": m["model"]}]}}
    tulis(pi + "/models.json", json.dumps({"providers": penyedia}))
    try:
        with open(pi + "/settings.json") as f:
            setelan = json.load(f)
        assert isinstance(setelan, dict)
    except (OSError, ValueError, AssertionError):
        setelan = {}
    # Batas memori untuk tiap perintah (LinuxRun.LIMIT), bukan untuk Pi sendiri, yang memesan alamat jauh lebih banyak dari yang dipakainya.
    setelan["shellCommandPrefix"] = m["batas"]
    setelan["retry"] = {"enabled": True, "maxRetries": 6, "baseDelayMs": 3000}  # 3, 6, 12, ... detik
    tulis(pi + "/settings.json", json.dumps(setelan, indent=2))
    aplikasi = "/run/voriella" if os.access("/run", os.W_OK) else RUMAH + "/run"
    tulis(aplikasi + "/alat.json", json.dumps(m["alat"]))
    tulis(aplikasi + "/aplikasi.ts", m["sambungan"])
    tulis(aplikasi + "/sistem.md", m["sistem"])
    percakapan = RUMAH + "/percakapan"
    for d in (percakapan, RUMAH + "/skill", RUMAH + "/kerja"):
        os.makedirs(d, exist_ok=True)
    lama = sorted((f for f in os.scandir(percakapan) if f.is_file(follow_symlinks=False)), key=lambda f: f.stat(follow_symlinks=False).st_mtime)
    for f in lama[:-300]:
        os.unlink(f.path)
    return [PI, "--mode", "rpc", "--offline", "--agent-dir", pi, "--provider", "anthropic" if m["claude"] else "openai" if m.get("chatgpt") else "aplikasi", "--model", m["model"],
            "--session-dir", percakapan, "--session-id", m["sesi"], "--system-prompt", aplikasi + "/sistem.md", "--extension", aplikasi + "/aplikasi.ts",
            "--skill", RUMAH + "/skill", "--no-context-files"] + (["--thinking", "low"] if m.get("chatgpt") else []), dict(os.environ, ALAT=aplikasi + "/alat.json", PI_SKIP_VERSION_CHECK="1", GAMBAR="3" if m.get("chatgpt") else "")


def main():
    m = json.loads(masuk.readline())
    s = ThreadingHTTPServer(("127.0.0.1", 0), Model)
    s.daemon_threads = True
    threading.Thread(target=s.serve_forever, daemon=True).start()
    perintah, env = siapkan(m, s.server_port)
    p = subprocess.Popen(perintah, stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.PIPE, cwd=RUMAH + "/kerja", env=env)
    galat = collections.deque(maxlen=20)
    g = threading.Thread(target=lambda: [galat.append(b.decode(errors="replace")) for b in p.stderr], daemon=True)
    g.start()

    def dengar():
        for b in masuk:
            o = json.loads(b)
            if o["k"] == "pi":
                try:
                    p.stdin.write(json.dumps(o["v"]).encode() + b"\n")
                    p.stdin.flush()
                except OSError:
                    return
            elif (q := menunggu.get(o["n"])) is not None:
                q.put(o)
        p.terminate()  # aplikasinya pergi

    threading.Thread(target=dengar, daemon=True).start()
    for b in p.stdout:
        try:
            v = json.loads(b)
        except ValueError:
            galat.append(b.decode(errors="replace"))
            continue
        # Yang sudah pernah dikirim sepotong-sepotong tidak diulang utuh di tiap potongan.
        if v.get("type") == "message_update":
            e = v.get("assistantMessageEvent") or {}
            if e.get("type") != "text_delta":
                continue
            v = {"type": "message_update", "assistantMessageEvent": {"type": "text_delta", "delta": e.get("delta", "")}}
        elif v.get("type") in ("turn_end", "agent_end", "tool_execution_update"):
            v = {"type": v["type"]}
        kirim({"k": "pi", "v": v})
    p.wait()
    g.join(2)
    kirim({"k": "mati", "sebab": "".join(galat)[-600:].strip()})


main()
