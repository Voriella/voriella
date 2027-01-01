#!/usr/bin/env bash
# Membangun app/layar/{layar.html,panduan.txt} dan mengujinya di browser.
# MODUL = node_modules dengan versi di package.json. BROWSER = folder peramban Playwright. IMAGE = image berisi Node dan pustaka peramban itu.
set -euo pipefail
cd "$(dirname "$0")/.."
docker run --rm --network none --memory 2g --cpus 3 -v "$PWD:/src" -v "${MODUL:-$PWD/layar/node_modules}:/src/layar/node_modules:ro" \
  -v "${BROWSER:-$HOME/.cache/ms-playwright}:/ms:ro" -w /src/layar --entrypoint sh "${IMAGE:?isi dengan image berisi Node, modul playwright, dan pustaka peramban}" -c 'node bangun.mjs /src/app/layar && node uji.mjs'
