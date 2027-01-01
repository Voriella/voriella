#!/usr/bin/env bash
# LinuxRun dengan agen Linux yang asli. Hanya di dalam kontainer sekali pakai dengan CAP_NET_ADMIN: agen mengubah / dan /run.
# Perlu bangun/agen: (cd agen && CGO_ENABLED=0 go build -trimpath -buildvcs=false -o ../bangun/agen .)
set -euo pipefail
[ -f /.dockerenv ] || { echo "hanya di dalam kontainer"; exit 2; }
cd "$(dirname "$0")/.."
out=/tmp/uji; mkdir -p $out
javac -d $out app/src/id/voriella/voriella/LinuxRun.java app/src/id/voriella/voriella/Lampiran.java uji/UjiLinux.java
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
java -cp $out id.voriella.voriella.UjiLinux
