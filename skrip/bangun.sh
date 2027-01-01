#!/usr/bin/env bash
# Membangun dist/voriella.apk di dalam kontainer, dan menandatanganinya. Folder kunci (satu berkas .keystore dan sandi) ada di luar repo: VORIELLA_KUNCI. Tanpa argumen; ujinya ikut dijalankan.
set -euo pipefail
cd "$(dirname "$0")/.."
K=$(readlink -f "${VORIELLA_KUNCI:-../voriella-kunci}")
mkdir -p bangun
if [ ! -f /.dockerenv ]; then
  exec docker run --rm --name voriella-bangun --network none --memory 4g --cpus 2 -v "$PWD:/src" -v "$K:/k:ro" -v /opt/android-sdk:/sdk:ro -w /src voriella-bangun:img skrip/bangun.sh
fi
uji/uji.sh > bangun/uji.log 2>&1 & uji=$!  # bersamaan dengan pembangunannya; APK hanya jadi bila keduanya lulus
bt=$(ls -d /sdk/build-tools/* | sort -V | tail -1); p=$(ls -d /sdk/platforms/android-* | sort -V | tail -1); o=bangun/apk; j=app/src/id/voriella/voriella
rm -rf $o; mkdir -p $o/{kelas,dex,isi/lib/arm64-v8a,isi/assets/{suara,asisten,layar,karakter,bahasa,lisensi}} dist
$bt/aapt2 compile --dir app/res -o $o/res.zip
$bt/aapt2 link -o $o/a.apk -I $p/android.jar --manifest app/AndroidManifest.xml --java $o/gen --stable-ids app/nomor-res.txt --emit-ids $o/nomor.txt $o/res.zip
sort -t= -k2 $o/nomor.txt > app/nomor-res.txt  # nomornya tetap antarversi: titik evolusi yang lebih lama memakainya
javac --release 17 -nowarn -classpath $p/android.jar -d $o/kelas $(find app/src $o/gen -name '*.java')
$bt/d8 --release --min-api 29 --lib $p/android.jar --output $o/dex $(find $o/kelas -name '*.class')
[ ! -f $p/data/api-versions.xml ] || skrip/periksa_api.py $bt/dexdump $p/data/api-versions.xml $o/dex/classes.dex
cp app/gvisor/*.so app/gemma/*.so app/suara/libtelinga.so $o/isi/lib/arm64-v8a/
cp app/gvisor/linux.json app/font/* $o/isi/assets/; cp app/suara/*.gz app/suara/*.txt $o/isi/assets/suara/; cp asisten/* $o/isi/assets/asisten/; cp app/layar/* $o/isi/assets/layar/; cp app/karakter/* $o/isi/assets/karakter/; cp app/bahasa/* $o/isi/assets/bahasa/; cp lisensi/* $o/isi/assets/lisensi/; cp LICENSE $o/isi/assets/lisensi/GPL-3.0.txt
(cd $o/dex && zip -q -X ../a.apk classes.dex); (cd $o/isi && zip -q -X -r ../a.apk lib assets)
$bt/zipalign -f -p 4 $o/a.apk $o/b.apk
wait $uji || { cat bangun/uji.log; exit 1; }; grep -c "^lulus" bangun/uji.log
$bt/apksigner sign --ks "$(ls /k/*.keystore)" --ks-pass file:/k/sandi --out dist/voriella.apk $o/b.apk
$bt/apksigner verify --print-certs dist/voriella.apk | grep -m1 SHA-256; echo "[apk] dist/voriella.apk"
