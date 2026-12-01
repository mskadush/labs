-- Run on the coordinator: sudo docker compose exec -T citus-coord psql -U app disputes < ops/citus/experiments.sql
-- Single shard: expect Task Count: 1.
EXPLAIN SELECT * FROM disputes WHERE consumer_id = 42;
-- Fan out: merchant_id is not the shard key; expect Task Count: 32.
EXPLAIN SELECT id FROM disputes WHERE merchant_id = 1 AND status = 'OPEN' ORDER BY created_at DESC LIMIT 20;
-- Shard-key rule: each of these errors, naming the distribution column.
CREATE UNIQUE INDEX ON disputes (intake_ref);
-- This one works: it includes consumer_id (the Lab 6 idempotency check becomes this).
CREATE UNIQUE INDEX one_open_dispute ON disputes (consumer_id, transaction_id) WHERE status = 'OPEN';
CREATE UNIQUE INDEX disputes_intake ON disputes (consumer_id, intake_ref);
-- Placement.
SELECT table_name, shardid, nodename FROM citus_shards ORDER BY 1, 2;
