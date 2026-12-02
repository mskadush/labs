#!/usr/bin/env bash
# Smoke on the lab11-mongo profile: 100k rows, service on mongo, a 20 s k6 run, the engine's exporter, then down -v and a data wipe.
# Run from the worktree root after `./gradlew :service:installDist`.
set -euo pipefail
source "$(dirname "$0")/smoke-lib.sh"
DATA=/workspace/skadush/lab-data/lab11/mongo
cleanup() {
  kill "${svc:-0}" 2>/dev/null || true
  dc --profile lab11-mongo --profile tools down -v || true
  wipe_dir "$DATA" WiredTiger.wt
}
wipe_dir "$DATA" WiredTiger.wt
trap cleanup EXIT
dc --profile lab11-mongo up -d postgres mongo-bench mongo-bench-exporter prometheus
wait_lab0_postgres
until dc exec -T mongo-bench mongosh --quiet --eval 'db.runCommand({ping:1})'; do sleep 2; done
dc exec -T mongo-bench mongosh bench --quiet < ops/lab11/seed-mongo.js
export DB_PASSWORD=app LAB11_PASSWORD=app LAB11_ENGINE=mongo
service/build/install/service/bin/service > /tmp/lab11-service-mongo.log 2>&1 &
svc=$!
wait_service
smoke_checks mongo-bench
