#!/usr/bin/env bash
# Smoke on the lab11-crdb profile: 100k rows, service on crdb, a 20 s k6 run, the engine's exporter, then down -v and a data wipe.
# Run from the worktree root after `./gradlew :service:installDist`.
set -euo pipefail
source "$(dirname "$0")/smoke-lib.sh"
DATA=/workspace/skadush/lab-data/lab11/crdb
cleanup() {
  kill "${svc:-0}" 2>/dev/null || true
  dc --profile lab11-crdb --profile tools down -v || true
  wipe_dir "$DATA" STORAGE_MIN_VERSION
}
wipe_dir "$DATA" STORAGE_MIN_VERSION
trap cleanup EXIT
dc --profile lab11-crdb up -d postgres crdb-bench prometheus
wait_lab0_postgres
until dc exec -T crdb-bench ./cockroach sql --insecure -e 'select 1'; do sleep 2; done
export DB_PASSWORD=app LAB11_PASSWORD=app LAB11_ENGINE=crdb
service/build/install/service/bin/service > /tmp/lab11-service-crdb.log 2>&1 &
svc=$!
wait_service
dc exec -T crdb-bench ./cockroach sql --insecure < ops/lab11/seed-crdb.sql
smoke_checks crdb-bench
