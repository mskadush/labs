#!/usr/bin/env bash
# Lab 4 smoke on a small dataset (20k disputes), under 3 minutes. Run from the repo root after
# `./gradlew :service:installDist`. Uses a separate compose project and tears everything down.
set -euo pipefail
DC="${DC:-sudo docker --config /home/debian/.docker compose}"
C="$DC -p lab4smoke"
PSQL="$C exec -T postgres psql -v ON_ERROR_STOP=1 -q -U app disputes"
trap '[ -n "${SVC:-}" ] && kill $SVC 2>/dev/null; $C down -v' EXIT
$C up -d postgres
until $C exec -T postgres pg_isready -U app -d disputes >/dev/null 2>&1; do sleep 1; done
DB_PASSWORD=app service/build/install/service/bin/service >/tmp/lab4-smoke-service.log 2>&1 &
SVC=$!
until curl -sf localhost:8080/ping >/dev/null; do sleep 1; done
$PSQL <<'SQL'
INSERT INTO transactions (consumer_id, merchant_id, amount_cents)
SELECT 1, 1, 100 FROM generate_series(1, 20000);
INSERT INTO disputes (transaction_id, consumer_id, merchant_id, status, notes, created_at, updated_at)
SELECT id, 1, 1, 'OPEN', 'x', now(), now() FROM transactions;
SQL
$PSQL < load/lab4/01-seed-text.sql
$PSQL < load/lab4/02-fts.sql
$PSQL < load/lab4/03-trgm.sql
echo "--- fts"; curl -sf 'localhost:8080/disputes/search?q=flight%20delayed%20-fraud' | head -c 300; echo
echo "--- ilike"; curl -sf 'localhost:8080/disputes/search?q=refund&mode=ilike' | head -c 200; echo
echo "--- trigram"; curl -sf 'localhost:8080/merchants/search?q=skyln%20air' | tee /dev/stderr | grep -q 'Sky Air'
echo; echo "--- update"; curl -sf -X POST 'localhost:8080/lab4/disputes/5/status?to=RESOLVED'; echo
curl -sf localhost:8080/metrics | grep -m1 'route="/disputes/search"'
$PSQL < load/lab4/hot.sql
$PSQL -c "EXPLAIN SELECT id FROM disputes, websearch_to_tsquery('english','refund') q WHERE search @@ q" | grep -q 'd_search'
echo SMOKE OK
