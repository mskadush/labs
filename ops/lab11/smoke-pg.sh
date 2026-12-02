#!/usr/bin/env bash
# Smoke on the lab11-pg profile: 200k rows, service on pg, a 20 s k6 run, one Prometheus query, then down.
# Run from the worktree root after `./gradlew :service:installDist`.
set -euo pipefail
source "$(dirname "$0")/smoke-lib.sh"
DATA=/workspace/skadush/lab-data/lab11/pg
cleanup() {
  kill "${svc:-0}" 2>/dev/null || true
  dc --profile lab11-pg --profile tools down -v || true
  wipe_dir "$DATA" PG_VERSION
}
wipe_dir "$DATA" PG_VERSION
trap cleanup EXIT
dc --profile lab11-pg up -d postgres pg-bench pg-bench-exporter prometheus
until dc exec -T pg-bench pg_isready -U app -d bench; do sleep 2; done
dc exec -T pg-bench psql -U app bench -v rows=200000 < load/lab11-seed.sql
DB_PASSWORD=app LAB11_PASSWORD=app LAB11_ENGINE=pg service/build/install/service/bin/service > /tmp/lab11-service.log 2>&1 &
svc=$!
until curl -fs localhost:8080/ping; do sleep 2; done
curl -fs "localhost:8080/disputes/1"; echo
curl -fs "localhost:8080/merchants/1/disputes?status=OPEN&from=2020-01-01T00:00:00Z&to=2030-01-01T00:00:00Z" | head -3
test "$(curl -s -o /dev/null -w '%{http_code}' -X POST 'localhost:8080/disputes?transactionId=999999999&consumerId=1&merchantId=1')" = 201
test "$(curl -s -o /dev/null -w '%{http_code}' -X POST 'localhost:8080/disputes?transactionId=999999999&consumerId=1&merchantId=1')" = 409
dc --profile tools run --rm -e RATE=50 -e DURATION=20s -e ROWS=200000 k6 run -o experimental-prometheus-rw /scripts/lab11.js
sleep 6
curl -fs 'localhost:19090/api/v1/query?query=sum(ktor_http_server_requests_seconds_count)' | grep -q '"result":\[{'
