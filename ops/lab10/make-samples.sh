#!/usr/bin/env bash
# Writes the two sample originals the k6 upload script sends.
set -euo pipefail
out="$(cd "$(dirname "$0")/../.." && pwd)/load/samples"
mkdir -p "$out"
ffmpeg -loglevel error -y -f lavfi -i testsrc=size=4000x3000 -frames:v 1 "$out/sample.jpg"
ffmpeg -loglevel error -y -f lavfi -i testsrc=size=1920x1080:rate=30 -f lavfi -i sine -t 60 \
  -c:v libx264 -c:a aac "$out/sample.mp4"
ls -l "$out"
