# Voriella

[English](README.md) | Bahasa Indonesia

Asisten AI untuk Android yang punya ruang kerjanya sendiri: Ubuntu kecil di gVisor, tanpa root, lengkap dengan Docker. Ia mengingat, membuat layar dan widget
buatannya sendiri, dan bisa mengerjakan sesuatu di aplikasi lain atas izinmu. Namanya dari void dan Oriella: cahaya yang lahir dari kehampaan.

- Android 10 ke atas, arm64. Otaknya langganan ChatGPT, Claude, server sendiri, atau Gemma yang berjalan di HP tanpa internet (unduhan 2,5 GB; modelnya kecil dan alatnya lebih sedikit).
- Bahasa Indonesia dan Inggris; bahasa lain bisa dibuatkan Voriella.
- Pohon evolusi: Voriella mengubah dan merakit kode aplikasinya sendiri di HP. Tiap hasilnya satu cabang yang bisa dipakai, diubah, atau dihapus, dan yang asli selalu ada. Evolusi otomatis, bila dinyalakan, meninjau permintaanmu tiap 1, 3, atau 7 hari dan hanya mengusulkan.

## Membangun

`skrip/bangun.sh` menjalankan uji dan menghasilkan `dist/voriella.apk`. Perlu Docker, image `voriella-bangun:img`, Android SDK di `/opt/android-sdk`, dan kunci
penandatangan, yang tidak ada di repo ini.

## Lisensi

Kode Voriella tulisan sendiri, dan lisensinya [GNU GPL v3](LICENSE). Gaya tampilannya terinspirasi [dsh-Go](https://github.com/ccch1mneyyy/dsh-Go). Yang dikemas atau diunduh dari pihak lain, dengan teks lisensi di [`lisensi`](lisensi):

| Bagian | Lisensi |
|---|---|
| gVisor yang diubah (`app/gvisor`: `librunsc`, `libgv_*`, `libjaring`) | [Apache-2.0 dan lainnya](lisensi/gVisor.txt) |
| TinyASR dan modelnya (`app/suara`) | [Apache-2.0](app/suara/TinyASR-LICENSE.txt) |
| Silero VAD (`app/suara/silero_vad.onnx.gz`) | [MIT](lisensi/Silero-VAD.txt) |
| Komponen layar A2UI, pustakanya, dan Material Icons (`layar`) | [Apache-2.0 dan lainnya](lisensi/layar.txt) |
| Huruf Figtree (`app/font`) | [OFL 1.1](app/font/Figtree-OFL.txt) |
| LiteRT-LM, yang menjalankan Gemma (`app/gemma`) | [Apache-2.0](lisensi/LiteRT-LM.txt) |
| Gemma 4 E2B, diunduh hanya bila dipilih | Apache-2.0 |
| Pi, mesin agennya, diunduh saat ruang disiapkan | MIT |
| Ubuntu, diunduh dari ubuntu.com | lisensi tiap paketnya |
