#!/bin/bash
# Generate synthetic 60 s AAC/M4A samples for AI-INT G2 (no real audio, no user data).
# Usage: g2_make_samples.sh <out-dir>
# Produces: s44100_mono.m4a s44100_stereo.m4a s48000_mono.m4a s48000_stereo.m4a (+ sha256 list)
set -euo pipefail
OUT="${1:?output dir required}"
command -v ffmpeg >/dev/null || { echo "ffmpeg not found" >&2; exit 69; }
mkdir -p "$OUT"
for rate in 44100 48000; do
  for ch in 1 2; do
    name=$([[ $ch == 1 ]] && echo mono || echo stereo)
    ffmpeg -v error -y \
      -f lavfi -i "sine=frequency=$((300 + ch * 100)):sample_rate=$rate:duration=60" \
      -f lavfi -i "anoisesrc=color=pink:amplitude=0.03:sample_rate=$rate:duration=60" \
      -filter_complex "[0:a][1:a]amix=inputs=2:duration=first,aformat=channel_layouts=$([[ $ch == 1 ]] && echo mono || echo stereo)" \
      -c:a aac -b:a 96k -ar "$rate" -ac "$ch" -movflags +faststart \
      "$OUT/s${rate}_${name}.m4a"
  done
done
(cd "$OUT" && shasum -a 256 *.m4a > SHA256SUMS)
ls -l "$OUT"
