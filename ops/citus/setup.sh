#!/usr/bin/env bash
# Builds the Citus cluster and copies the Lab 0 seed into it. Needs `up -d --profile lab7` and a seeded base Postgres.
set -euo pipefail
cd "$(dirname "$0")/../.."
DC="${DC:-sudo docker --config /home/debian/.docker compose} --profile lab7"
coord() { $DC exec -T citus-coord psql -v ON_ERROR_STOP=1 -q -U app disputes "$@"; }
base() { $DC exec -T postgres psql -v ON_ERROR_STOP=1 -q -U app disputes "$@"; }

for node in citus-coord citus-w1 citus-w2; do
  until $DC exec -T "$node" pg_isready -U app -d disputes >/dev/null 2>&1; do sleep 1; done
done

coord < ops/citus/cluster.sql
coord < ops/citus/schema.sql

copy() { # table, source select, target columns
  base -c "COPY ($2) TO STDOUT" | coord -c "COPY $1 ($3) FROM STDIN"
}
copy transactions "SELECT id, consumer_id, merchant_id, amount_cents, created_at FROM transactions" \
  "id, consumer_id, merchant_id, amount_cents, created_at"
copy disputes "SELECT id, transaction_id, consumer_id, merchant_id, status, notes, version, created_at, updated_at, 'seed-' || id FROM disputes" \
  "id, transaction_id, consumer_id, merchant_id, status, notes, version, created_at, updated_at, intake_ref"

coord <<'SQL'
SELECT setval('transactions_id_seq', (SELECT max(id) FROM transactions));
SELECT setval('disputes_id_seq', (SELECT max(id) FROM disputes));
INSERT INTO dispute_events (consumer_id, dispute_id, type, actor)
  SELECT consumer_id, id, 'OPENED', 'seed' FROM disputes WHERE status = 'OPEN';
ANALYZE;
SELECT table_name, count(*) AS shards FROM citus_shards GROUP BY 1 ORDER BY 1;
SQL
