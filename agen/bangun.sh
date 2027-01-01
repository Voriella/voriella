#!/usr/bin/env bash
# Agen Linux di dalam ruang (proses pertamanya), menjadi app/gvisor/liblinuxagen.so.
set -euo pipefail
cd "$(dirname "$0")"
go vet ./... && go test ./...
CGO_ENABLED=0 GOOS=linux GOARCH=arm64 go build -trimpath -buildvcs=false -ldflags '-s -w' -o ../app/gvisor/liblinuxagen.so .
