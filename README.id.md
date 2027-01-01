# Voriella

[English](README.md) | Bahasa Indonesia

Asisten AI untuk Android yang punya ruang kerjanya sendiri: Ubuntu kecil di gVisor, tanpa root, lengkap dengan Docker. Ia mengingat, membuat layar dan widget
buatannya sendiri, dan bisa mengerjakan sesuatu di aplikasi lain atas izinmu. Namanya dari void dan Oriella: cahaya yang lahir dari kehampaan.

- Android 10 ke atas, arm64. Otaknya langganan ChatGPT, Claude, atau server sendiri.
- Bahasa Indonesia dan Inggris; bahasa lain bisa dibuatkan Voriella.

## Membangun

`skrip/bangun.sh` menjalankan uji dan menghasilkan `dist/voriella.apk`. Perlu Docker, image `voriella-bangun:img`, Android SDK di `/opt/android-sdk`, dan kunci
penandatangan, yang tidak ada di repo ini.

## Lisensi

Kode Voriella tulisan sendiri, dan lisensinya di [LICENSE](LICENSE). Yang dikemas atau diunduh dari pihak lain:

| Bagian | Lisensi |
|---|---|
| gVisor (`app/gvisor`: `librunsc`, `libgv_*`, `libjaring`) | Apache-2.0 |
| TinyASR dan modelnya (`app/suara`) | Apache-2.0 |
| Silero VAD (`app/suara/silero_vad.onnx.gz`) | MIT |
| Komponen layar A2UI dan Material Icons (`layar`) | Apache-2.0 |
| Huruf Figtree (`app/font`) | OFL 1.1 |
| Pi, mesin agennya, diunduh saat ruang disiapkan | MIT |
| Ubuntu, diunduh dari ubuntu.com | lisensi tiap paketnya |
