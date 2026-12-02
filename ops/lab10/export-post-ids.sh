#!/usr/bin/env bash
# Writes load/post-ids.json: the READY image posts, which Lab 13 reads to fetch w640.webp.
set -euo pipefail
DC="sudo docker --config /home/debian/.docker compose"
out="$(cd "$(dirname "$0")/../.." && pwd)/load/post-ids.json"
$DC exec -T postgres psql -U app -d disputes -qtAX \
  -c "SELECT coalesce(json_agg(id ORDER BY created_at), '[]') FROM posts WHERE status = 'READY' AND kind = 'IMAGE'" > "$out"
jq length "$out"
