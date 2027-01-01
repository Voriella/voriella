#!/usr/bin/env python3
"""Menolak APK yang memanggil API Android yang belum ada di versi tertua yang didukung. Yang begitu lolos kompilasi, lalu mati di HP lama.

    skrip/periksa_api.py DEXDUMP API_VERSIONS_XML CLASSES_DEX
"""
import re
import subprocess
import sys
from xml.etree import ElementTree

TERTUA = 29

# Hanya dipanggil sesudah memeriksa Build.VERSION.SDK_INT.
DIJAGA = """
android/accessibilityservice/AccessibilityService$ScreenshotResult.getColorSpace()Landroid/graphics/ColorSpace;
android/accessibilityservice/AccessibilityService$ScreenshotResult.getHardwareBuffer()Landroid/hardware/HardwareBuffer;
android/app/ActivityOptions.setPendingIntentBackgroundActivityStartMode(I)Landroid/app/ActivityOptions;
android/content/res/Resources.addLoaders([Landroid/content/res/loader/ResourcesLoader;)V
android/content/res/loader/ResourcesLoader.<init>()V
android/content/res/loader/ResourcesLoader.addProvider(Landroid/content/res/loader/ResourcesProvider;)V
android/content/res/loader/ResourcesProvider.loadFromApk(Landroid/os/ParcelFileDescriptor;)Landroid/content/res/loader/ResourcesProvider;
android/content/pm/PackageInstaller$SessionParams.setRequireUserAction(I)V
android/view/Window.setDecorFitsSystemWindows(Z)V
android/view/WindowInsets.getInsets(I)Landroid/graphics/Insets;
android/view/WindowInsets$Type.displayCutout()I
android/view/WindowInsets$Type.ime()I
android/view/WindowInsets$Type.systemBars()I
""".split()
# Ada sejak Android 1, tetapi hanya tercatat pada AbstractStringBuilder.
DIJAGA += ["java/lang/StringBuilder.setCharAt(IC)V", "java/lang/StringBuilder.setLength(I)V"]


class Android:
    """Isi api-versions.xml: sejak versi berapa suatu kelas dan anggotanya ada."""

    def __init__(self, berkas):
        self.kelas = {k.get("name"): k for k in ElementTree.parse(berkas).getroot().findall("class")}

    @staticmethod
    def angka(e, bawaan):
        return int(e.get("since", str(bawaan)).split(".")[0])

    def sejak(self, kelas, anggota):
        """Versi pertama yang memilikinya, sendiri atau dari induknya; None bila tidak tercatat."""
        k = self.kelas.get(kelas)
        if k is None:
            return None
        lahir, ketemu = self.angka(k, 1), []
        for e in k:
            if e.tag in ("method", "field") and e.get("name") == anggota:
                ketemu.append(max(lahir, self.angka(e, lahir)))
            elif e.tag in ("extends", "implements"):
                v = self.sejak(e.get("name"), anggota)
                if v is not None:
                    ketemu.append(max(lahir, v))
        return min(ketemu) if ketemu else None


def main():
    dexdump, versi, dex = sys.argv[1:4]
    android = Android(versi)
    isi = subprocess.check_output([dexdump, "-d", dex]).decode("utf-8", "replace")
    dipakai = {(k, n + t if t[0] == "(" else n) for k, n, t in re.findall(r"L([^;\s]+);\.([^:\s(]+):(\S+)", isi) if k in android.kelas}
    salah = 0
    for kelas, anggota in sorted(dipakai):
        nama, v = kelas + "." + anggota, android.sejak(kelas, anggota)
        if nama in DIJAGA or v is not None and v <= TERTUA:
            continue
        salah += 1
        print("tidak ada di API %d: %s (%s)" % (TERTUA, nama, "tidak tercatat" if v is None else "sejak %d" % v))
    print("[api] %d panggilan, %d salah" % (len(dipakai), salah))
    return 1 if salah else 0


if __name__ == "__main__":
    sys.exit(main())
