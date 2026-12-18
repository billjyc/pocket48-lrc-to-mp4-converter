#!/bin/bash
# Generate a temporary self-signed cert for local AI-INT runs (127.0.0.1 via adb reverse).
# Usage: make-local-tls.sh <out-dir>   -> key.pem (private, mode 600) and cert.pem.
# After regenerating, copy cert.pem to app/src/aiInt/res/raw/ai_int_local_cert.pem and rebuild aiInt.
set -euo pipefail
OUT="${1:?output dir required}"
mkdir -p "$OUT"
openssl req -x509 -newkey rsa:2048 -nodes -keyout "$OUT/key.pem" -out "$OUT/cert.pem" -days 30 \
  -subj "/CN=127.0.0.1" -addext "subjectAltName=IP:127.0.0.1,DNS:localhost" >/dev/null 2>&1
chmod 600 "$OUT/key.pem"
echo "wrote $OUT/cert.pem and $OUT/key.pem"
