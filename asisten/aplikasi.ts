// Alat HP untuk Pi. Tiap panggilan diteruskan ke aplikasi, yang memeriksa isiannya, menanyakan izin, dan menjalankannya:
// tidak ada yang diputuskan di sini, sebab berkas ini berada di ruang yang bisa diubah Voriella.
import { readdirSync, readFileSync } from "node:fs";

export default function (pi: any) {
	for (const t of JSON.parse(readFileSync(process.env.ALAT!, "utf8"))) {
		pi.registerTool({
			name: t.name,
			label: t.name,
			description: t.description,
			parameters: t.input_schema,
			async execute(_id: string, params: any, signal: AbortSignal | undefined, _update: any, ctx: any) {
				const s = await ctx.ui.input("aplikasi:alat", JSON.stringify({ name: t.name, input: params }), { signal });
				if (s === undefined) throw new Error("Dihentikan pengguna.");
				const r = JSON.parse(s);
				if (!r.ok) throw new Error(r.out);
				const content: any[] = [{ type: "text", text: r.out }];
				if (r.gambar) content.push({ type: "image", data: r.gambar, mimeType: "image/jpeg" });
				return { content, details: {} };
			},
		});
	}
	// Gambar layar yang lama tidak dikirim lagi: tiap langkah menambah satu. Di Claude dibiarkan, sebab riwayatnya tidak boleh diubah.
	if (process.env.GAMBAR) pi.on("context", (e: any) => {
		let left = Number(process.env.GAMBAR), sent = left;
		for (let i = e.messages.length - 1; i >= 0; i--) {
			const m = e.messages[i];
			const user = m.role === "user";
			if (!user && m.role !== "toolResult" || !Array.isArray(m.content) || !m.content.some((c: any) => c.type === "image")) continue;
			if ((user ? sent-- : left--) > 0) continue;
			m.content = m.content.map((c: any) => (c.type === "image" ? { type: "text", text: user ? "(gambar lama dari pengguna, sudah tidak dilampirkan; baca lagi berkasnya bila perlu)" : "(gambar lama, sudah tidak dilampirkan)" } : c));
		}
		return { messages: e.messages };
	});
	// Membaca folder: isinya, bukan galat.
	pi.on("tool_result", (e: any) => {
		if (e.toolName !== "read" || !e.isError || !JSON.stringify(e.content).includes("EISDIR")) return;
		try {
			const all = readdirSync(e.input.path, { withFileTypes: true }).map((f) => f.name + (f.isDirectory() ? "/" : "")).sort();
			const more = all.length > 200 ? `\n(${all.length - 200} lagi)` : "";
			return { content: [{ type: "text", text: `${e.input.path} adalah folder. Isinya:\n${all.slice(0, 200).join("\n") || "(kosong)"}${more}` }], isError: false };
		} catch {
			return;
		}
	});
}
