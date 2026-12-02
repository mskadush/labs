#!/usr/bin/env bash
# Smoke on the lab11-mysql profile: 100k rows, service on mysql, a 20 s k6 run, the engine's exporter, then down -v and a data wipe.
# Run from the worktree root after `./gradlew :service:installDist`.
set -euo pipefail
source "$(dirname "$0")/smoke-lib.sh"
DATA=/workspace/skadush/lab-data/lab11/mysql
cleanup() {
  kill "${svc:-0}" 2>/dev/null || true
  dc --profile lab11-mysql --profile tools down -v || true
  wipe_dir "$DATA" ibdata1
}
wipe_dir "$DATA" ibdata1
trap cleanup EXIT
dc --profile lab11-mysql up -d postgres mysql-bench mysql-bench-exporter prometheus
wait_lab0_postgres
until dc exec -T mysql-bench mysql -h127.0.0.1 -uapp -papp bench -e 'select 1' 2>/dev/null; do sleep 2; done
export DB_PASSWORD=app LAB11_PASSWORD=app LAB11_ENGINE=mysql
service/build/install/service/bin/service > /tmp/lab11-service-mysql.log 2>&1 &
svc=$!
wait_service
dc exec -T mysql-bench mysql -uapp -papp bench < ops/lab11/seed-mysql.sql
smoke_checks mysql-bench
