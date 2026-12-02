#!/usr/bin/env bash
# 12f smoke: 20k vectors, HNSW and IVFFlat builds, recall against the exact scan.
set -euo pipefail
cd "$(dirname "$0")/../.."
source ops/lab12/smoke-lib.sh
cleanup() { stop_service; dc --profile lab12f down -v; wipe_dir "$DATA/pgvector" pgdata/PG_VERSION; }
trap cleanup EXIT

wipe_dir "$DATA/pgvector" pgdata/PG_VERSION
dc --profile lab12f up -d postgres pgvector
vectors_ready() { dc exec -T pgvector psql -U app -d vectors -Atc "SELECT to_regclass('post_vectors')" | grep -q post_vectors; }
until_ok 60 dc exec -T postgres pg_isready -U app -d disputes
until_ok 120 vectors_ready
start_service
POSTS=20000 ops/lab12/seed-vectors.sh
for MODE in hnsw ivfflat; do
  B=$(curl -fs -X POST "localhost:8080/lab12/f/index?mode=$MODE")
  echo "$MODE: $B"
  R=$(curl -fs "localhost:8080/lab12/f/recall?mode=$MODE&queries=5&posts=20000&ef=100&probes=20")
  echo "$MODE: $R"
  check "$MODE recall above 0.5" python3 -I -c 'import sys; sys.exit(0 if float(sys.argv[1]) > 0.5 else 1)' "$(echo "$R" | jget recall)"
done
check "metric present" metric_present lab12_query_seconds_count
echo "SMOKE 12f OK"
