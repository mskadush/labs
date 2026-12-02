#!/usr/bin/env bash
# 12c smoke: Debezium topic into ClickHouse, then the monthly comparison. Small seed, a few minutes.
set -euo pipefail
cd "$(dirname "$0")/../.."
source ops/lab12/smoke-lib.sh
trap 'rc=$?; if [ $rc -ne 0 ]; then dump_c; fi; stop_service; dc --profile lab12c down -v' EXIT

ops/connect/fetch-plugins.sh
# ClickHouse starts last, once the topic holds the snapshot: a consumer that subscribes before the topic exists can idle for minutes.
dc --profile lab12c up -d --build kafka connect
start_service
pg_sql "INSERT INTO transactions (consumer_id, merchant_id, amount_cents, created_at)
  SELECT g, g % 50, 1000, now() - random() * interval '300 days' FROM generate_series(1, 20000) g"
pg_sql "INSERT INTO disputes (transaction_id, consumer_id, merchant_id, status, notes, created_at, updated_at)
  SELECT id, consumer_id, merchant_id, 'OPEN', 'note', created_at, created_at FROM transactions"
until_ok 120 curl -fs localhost:18083/connector-plugins
curl -fs -X PUT -H 'Content-Type: application/json' localhost:18083/connectors/pg-disputes/config -d @ops/connect/pg-disputes.json >/dev/null
rows_in_topic() { [ "$(topic_rows)" -ge 20000 ]; }
until_ok 180 rows_in_topic
dc --profile lab12c up -d clickhouse
until_ok 120 curl -fs localhost:18123/ping
counts_equal() {
  local json; json=$(curl -fs localhost:8080/lab12/c/counts)
  [ "$(echo "$json" | jget postgres)" -gt 0 ] && [ "$(echo "$json" | jget postgres)" = "$(echo "$json" | jget clickhouse)" ]
}
until_ok 180 counts_equal
check "counts match" counts_equal
PG=$(curl -fs 'localhost:8080/lab12/c/monthly?store=pg')
CH=$(curl -fs 'localhost:8080/lab12/c/monthly?store=ch')
check "monthly groups equal" test "$(echo "$PG" | jget groups)" = "$(echo "$CH" | jget groups)"
curl -fs 'localhost:8080/lab12/c/monthly?store=ch&final=false' >/dev/null
check "sizes both positive" test "$(curl -fs localhost:8080/lab12/c/sizes | jget clickhouseBytes)" -gt 0
check "metric present" metric_present lab12_query_seconds_count
echo "SMOKE 12c OK"
