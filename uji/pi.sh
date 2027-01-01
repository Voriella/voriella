#!/usr/bin/env bash
# AsistenPi dengan agen Linux dan Pi yang asli. Hanya di dalam kontainer sekali pakai dengan CAP_NET_ADMIN, dan dengan Pi (versi komputer ini) di /pi.
# Perlu bangun/{agen,json.jar}; lihat linux.sh.
set -euo pipefail
[ -f /.dockerenv ] || { echo "hanya di dalam kontainer"; exit 2; }
cd "$(dirname "$0")/.."
out=/tmp/uji; mkdir -p $out /opt /voriella; cp -r /pi /opt/pi
J=app/src/id/voriella/voriella
javac -d $out -cp bangun/json.jar $J/Kata.java $J/LinuxRun.java $J/Lampiran.java $J/AsistenPercakapan.java $J/AsistenOtak.java $J/AsistenChatgpt.java $J/AsistenAgen.java $J/Langkah.java $J/AsistenPi.java uji/UjiPi.java
python3 - <<'P' &
import fcntl, socket, struct
s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
fcntl.ioctl(s, 0x8916, struct.pack('16sH2x4s8x', b'lo:1', socket.AF_INET, socket.inet_aton('10.0.2.2')))  # SIOCSIFADDR
l = socket.create_server(('10.0.2.2', 1))
while True: l.accept()[0].recv(4096)
P
sleep 1
export LINUX_PORT=40123
LINUX_TOKEN=uji bangun/agen &
sleep 1
java -cp $out:bangun/json.jar id.voriella.voriella.UjiPi
