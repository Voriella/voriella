#!/usr/bin/env bash
# Membangun app/suara/libtelinga.so dari sumber TinyASR (https://github.com/dkaraush/tinyasr, c2e03f26442ab2e4b9e14c3919a85eede2f86d84, Apache-2.0).
# suara/bangun.sh <folder sumber tinyasr>; perlu docker dan NDK di $ANDROID_NDK_HOME. Model di app/suara berasal dari models/ di sumber itu.
set -euo pipefail
cd "$(dirname "$0")/.."
src=$(realpath "$1"); ndk=${ANDROID_NDK_HOME:-/opt/android-sdk/ndk/27.1.12297006}; out=$PWD/build/suara; mkdir -p "$out"
docker run --rm --cpus 4 --memory 4g -v "$src/src:/w/src:ro" -v "$src/include:/w/include:ro" -v "$src/Cargo.toml:/w/Cargo.toml:ro" -v "$out:/o" rust:1-slim \
  bash -c 'rustup target add aarch64-linux-android >/dev/null 2>&1; cd /w && CARGO_TARGET_DIR=/tmp/t cargo build --release --features c-api --target aarch64-linux-android && cp /tmp/t/aarch64-linux-android/release/libtinyasr.a /o/'
cc="$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin/aarch64-linux-android29-clang"
"$cc" -O2 -Wall -s -fPIE -pie -Wl,-z,max-page-size=16384,--gc-sections -I "$src/include" -o app/suara/libtelinga.so suara/telinga.c "$out/libtinyasr.a" -lm -ldl
"$cc" -O2 -s -static -Wl,--gc-sections,--defsym=dlsym=abort -I "$src/include" -o "$out/telinga-static" suara/telinga.c "$out/libtinyasr.a" -lm  # untuk dicoba dengan qemu
ls -la app/suara
