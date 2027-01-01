#!/bin/bash
# Pohon evolusi, di ruang Voriella: kode sumbernya, satu cabang git untuk tiap titik, dan alat perakitnya.
#   evolusi.sh siapkan VERSI | mulai TITIK INDUK VERSI | lanjut TITIK | rakit TITIK | gabung TITIK VERSI
ulimit -S -v unlimited 2>/dev/null || true  # Java memesan alamat jauh lebih banyak dari yang dipakainya
set -euo pipefail; export LC_ALL=C.UTF-8  # javac membaca sumbernya menurut ini
E=${EVOLUSI:-/voriella/evolusi}; K=$E/kode; A=$E/alat; J=$A/android.jar
ASAL=${ASAL:-https://github.com/Voriella/voriella}

ambil() {  # url sidik tujuan
  [ -f "$3" ] && echo "$2  $3" | sha256sum -c --quiet 2>/dev/null && return
  curl -fsSL --retry 3 -o "$3.baru" "$1"; echo "$2  $3.baru" | sha256sum -c --quiet; mv "$3.baru" "$3"
}
titik() { [[ "$1" =~ ^[1-9][0-9]{0,5}$ ]] || { echo "Nomor titiknya salah: $1"; exit 2; }; }
bersih() {
  [ -z "$(git status --porcelain)" ] || { echo "Masih ada perubahan yang belum di-commit."; git status --short | head; exit 1; }
}
dasar() { git tag --merged HEAD --sort=-v:refname 'v[0-9]*' | head -1; }
versi() { git rev-parse -q --verify "v$1^{commit}" >/dev/null || git fetch -q --tags "$ASAL"; git rev-parse -q --verify "v$1^{commit}" >/dev/null || { echo "Versi $1 tidak ada di $ASAL."; exit 1; }; }
di() { cd "$K"; [ "$(git branch --show-current)" = "titik/$1" ] || { bersih; git switch -q "titik/$1"; }; }

siapkan() {
  mkdir -p "$A"; export DEBIAN_FRONTEND=noninteractive
  kurang=; for x in javac aapt2 git curl zip unzip; do command -v $x >/dev/null || kurang+=" $x"; done
  if [ -n "$kurang" ]; then
    echo "Memasang alat pembangun"; apt-get update -qq
    apt-get install -y -qq --no-install-recommends git zip unzip curl ca-certificates aapt openjdk-17-jdk-headless >/dev/null; apt-get clean
  fi
  echo "Memeriksa pustaka Android"
  ambil https://dl.google.com/dl/android/maven2/com/android/tools/r8/8.13.17/r8-8.13.17.jar d31fd0dc751d48740009cdd9a485126acb1d0d14c59b9f05579479940f4adf74 "$A/r8.jar"
  ambil https://repo1.maven.org/maven2/org/json/json/20240303/json-20240303.jar 3cf6cd6892e32e2b4c1c39e0f52f5248a2f5b37646fdfbb79a66b46b618414ed "$A/json.jar"
  if [ ! -f "$J" ]; then
    ambil https://dl.google.com/android/repository/platform-34-ext12_r01.zip b8349ff89d0bc40d26c712dcc5eb36ee60f40e203d7589bd4599b9237e98329a "$A/sdk.zip"
    unzip -q -o -j "$A/sdk.zip" '*/android.jar' -d "$A"; rm "$A/sdk.zip"
  fi
  if [ ! -d "$K/.git" ]; then
    echo "Mengunduh kode Voriella"; rm -rf "$K"; GIT_TERMINAL_PROMPT=0 git clone -q "$ASAL" "$K"
  fi
  cd "$K"; git config user.name Voriella; git config user.email voriella@localhost; git config merge.conflictStyle diff3; git config advice.detachedHead false
  versi "$1"; echo "Siap: $K"
}

mulai() {
  titik "$1"; cd "$K"; bersih
  if [ "$2" = 0 ]; then versi "$3"; git switch -q -C "titik/$1" "v$3"; else titik "$2"; git switch -q -C "titik/$1" "titik/$2"; fi
  git config "branch.titik/$1.induk" "$2"
  if [ ! -f EVOLUSI.md ]; then
    printf '# Evolusi\n\nSatu bagian untuk tiap permintaan pengguna. Yang tertulis di sini harus tetap ada sesudah digabung dengan versi baru.\n' > EVOLUSI.md
    git add EVOLUSI.md; git commit -q -m "Mulai berevolusi"
  fi
  echo "Titik $1 dari $([ "$2" = 0 ] && echo "Voriella $3" || echo "titik $2"), di $K"
}

rakit() {
  titik "$1"; di "$1"; bersih; o=$E/rakit; v=$(dasar)
  if grep -rlE '^(<{7}|>{7}) ' app asisten skrip uji EVOLUSI.md; then echo "Masih ada tanda bentrok di berkas di atas."; exit 1; fi
  if ! git diff --quiet "$v" HEAD -- app/AndroidManifest.xml app/res/xml app/gvisor app/suara/libtelinga.so; then
    echo "Manifest, app/res/xml, dan program bawaan dipakai dari aplikasi yang terpasang, jadi tidak bisa diubah. Kembalikan: git checkout $v -- app/AndroidManifest.xml app/res/xml app/gvisor app/suara/libtelinga.so"; exit 1
  fi
  rm -rf "$o"; mkdir -p "$o"/{kelas,isi/assets/{asisten,layar,karakter,bahasa}}
  echo "Menguji dan merakit"
  (JSON_JAR=$A/json.jar uji/uji.sh > "$o/uji.log" 2>&1) & uji=$!
  aapt2 compile --dir app/res -o "$o/res.zip"
  aapt2 link -o "$o/titik.zip" -I "$J" --manifest app/AndroidManifest.xml --java "$o/gen" --stable-ids app/nomor-res.txt "$o/res.zip"
  javac -J-Xmx600m -encoding UTF-8 --release 17 -nowarn -classpath "$J" -d "$o/kelas" $(find app/src "$o/gen" -name '*.java') 2> "$o/javac.log" || { grep -A3 'error:' "$o/javac.log" | head -60; exit 1; }
  java -Xmx512m -cp "$A/r8.jar" com.android.tools.r8.D8 --release --min-api 29 --lib "$J" --output "$o" $(find "$o/kelas" -name '*.class')
  wait $uji || { tail -30 "$o/uji.log"; echo "Ujinya gagal. Perbaiki dulu."; exit 1; }
  i=$o/isi/assets; cp app/gvisor/linux.json app/font/* $i/; cp asisten/* $i/asisten/; cp app/layar/* $i/layar/; cp app/karakter/* $i/karakter/; cp app/bahasa/* $i/bahasa/
  echo "$1 $(git config "branch.titik/$1.induk") ${v#v}" > $i/titik.txt
  (cd "$o" && zip -q -X titik.zip classes*.dex); (cd "$o/isi" && zip -q -X -r ../titik.zip assets)
  mv "$o/titik.zip" "$E/$1.zip"; rm -rf "$o"
  echo "Jadi: $E/$1.zip ($(du -h "$E/$1.zip" | cut -f1))"
}

gabung() {
  titik "$1"; di "$1"; bersih; versi "$2"; lama=$(dasar)
  git tag -f "sebelum-$1" >/dev/null
  echo "== Yang baru dari $lama ke v$2"; git log --no-merges --format='- %s' "$lama..v$2"
  echo; echo "== Diubah keduanya"; comm -12 <(git diff --name-only "$lama" HEAD | sort) <(git diff --name-only "$lama" "v$2" | sort)
  echo; if git merge --no-edit "v$2" > "$E/gabung.log" 2>&1; then echo "== Tergabung tanpa bentrok"; else echo "== Bentrok"; git diff --name-only --diff-filter=U; fi
  echo; echo "== Permintaan pengguna yang harus tetap ada"; cat EVOLUSI.md
  echo; echo "Batal: git merge --abort, atau git reset --hard sebelum-$1"
}

case "${1:-}" in
  siapkan) siapkan "$2" ;;
  mulai) mulai "$2" "$3" "$4" ;;
  lanjut) titik "$2"; di "$2"; echo "Di titik $2, $K"; cat EVOLUSI.md ;;
  rakit) rakit "$2" ;;
  gabung) gabung "$2" "$3" ;;
  *) sed -n 3p "$0"; exit 2 ;;
esac
