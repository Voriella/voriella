#!/usr/bin/env bash
# Otak dan putaran asisten dengan model tiruan. Perlu JDK; JSON_JAR = org.json (di Android sudah ada).
set -euo pipefail
cd "$(dirname "$0")/.."
out=bangun; rm -rf "$out/k"; mkdir -p "$out/k"
javac -d "$out/k" -cp "${JSON_JAR:-$out/json.jar}" app/src/id/voriella/voriella/Kata.java app/src/id/voriella/voriella/Lampiran.java app/src/id/voriella/voriella/AsistenPercakapan.java app/src/id/voriella/voriella/AsistenOtak.java app/src/id/voriella/voriella/AsistenChatgpt.java app/src/id/voriella/voriella/AsistenAgen.java app/src/id/voriella/voriella/Langkah.java uji/Uji.java
java -cp "$out/k:${JSON_JAR:-$out/json.jar}" id.voriella.voriella.Uji
javac -d "$out/k" -cp "$out/k:${JSON_JAR:-$out/json.jar}" uji/UjiChatgpt.java
java -cp "$out/k:${JSON_JAR:-$out/json.jar}" id.voriella.voriella.UjiChatgpt
javac -d "$out/k" -cp "$out/k:${JSON_JAR:-$out/json.jar}" app/src/id/voriella/voriella/AsistenDengar.java uji/UjiDengar.java
java -cp "$out/k:${JSON_JAR:-$out/json.jar}" id.voriella.voriella.UjiDengar ${REKAMAN:-}
javac -d "$out/k" -cp "$out/k:${JSON_JAR:-$out/json.jar}" app/src/id/voriella/voriella/LayarBerkas.java uji/UjiLayar.java
java -cp "$out/k:${JSON_JAR:-$out/json.jar}" id.voriella.voriella.UjiLayar
javac -d "$out/k" app/src/id/voriella/voriella/Tulisan.java uji/UjiTulisan.java
java -cp "$out/k" id.voriella.voriella.UjiTulisan
javac -d "$out/k" -cp "$out/k:${JSON_JAR:-$out/json.jar}" app/src/id/voriella/voriella/Riwayat.java uji/UjiRiwayat.java
java -cp "$out/k:${JSON_JAR:-$out/json.jar}" id.voriella.voriella.UjiRiwayat
javac -d "$out/k" -cp "$out/k:${JSON_JAR:-$out/json.jar}" app/src/id/voriella/voriella/TanganAturan.java uji/UjiTangan.java
java -cp "$out/k:${JSON_JAR:-$out/json.jar}" id.voriella.voriella.UjiTangan
javac -d "$out/k" -cp "$out/k" app/src/id/voriella/voriella/AsistenPanggil.java uji/UjiPanggil.java
java -cp "$out/k" id.voriella.voriella.UjiPanggil
javac -d "$out/k" -cp "$out/k:${JSON_JAR:-$out/json.jar}" app/src/id/voriella/voriella/Rumus.java app/src/id/voriella/voriella/Jalur.java app/src/id/voriella/voriella/WidgetRancangan.java uji/UjiWidget.java
java -cp "$out/k:${JSON_JAR:-$out/json.jar}" id.voriella.voriella.UjiWidget
javac -d "$out/k" -cp "$out/k:${JSON_JAR:-$out/json.jar}" app/src/id/voriella/voriella/IsiDayaRancangan.java uji/UjiIsiDaya.java
java -cp "$out/k:${JSON_JAR:-$out/json.jar}" id.voriella.voriella.UjiIsiDaya
javac -d "$out/k" -cp "$out/k:${JSON_JAR:-$out/json.jar}" app/src/id/voriella/voriella/LinuxRun.java app/src/id/voriella/voriella/AsistenPi.java uji/UjiUlang.java
java -cp "$out/k:${JSON_JAR:-$out/json.jar}" id.voriella.voriella.UjiUlang
javac -d "$out/k" -cp "$out/k:${JSON_JAR:-$out/json.jar}" app/src/id/voriella/voriella/Rilis.java uji/UjiRilis.java
java -cp "$out/k:${JSON_JAR:-$out/json.jar}" id.voriella.voriella.UjiRilis
javac -d "$out/k" -cp "$out/k:${JSON_JAR:-$out/json.jar}" app/src/id/voriella/voriella/Pohon.java uji/UjiPohon.java
java -cp "$out/k:${JSON_JAR:-$out/json.jar}" id.voriella.voriella.UjiPohon
javac -d "$out/k" -cp "$out/k:${JSON_JAR:-$out/json.jar}" app/src/id/voriella/voriella/Usulan.java uji/UjiUsulan.java
java -cp "$out/k:${JSON_JAR:-$out/json.jar}" id.voriella.voriella.UjiUsulan
javac -d "$out/k" -cp "$out/k" uji/UjiKata.java
java -cp "$out/k" id.voriella.voriella.UjiKata
javac -d "$out/k" app/src/id/voriella/voriella/WaktuKata.java uji/UjiWaktu.java
java -cp "$out/k" id.voriella.voriella.UjiWaktu
! command -v python3 >/dev/null || python3 skrip/kata.py
