-- Seeds bench.disputes in Postgres; the one-open index goes on last, after the bulk load.
-- Usage: psql -v rows=50000000 -h localhost -p 5440 -U app bench -f load/lab11-seed.sql
CREATE TABLE IF NOT EXISTS disputes (
  id bigserial PRIMARY KEY,
  transaction_id bigint NOT NULL,
  consumer_id bigint NOT NULL,
  merchant_id bigint NOT NULL,
  status text NOT NULL,
  notes text,
  version int NOT NULL DEFAULT 0,
  created_at timestamptz NOT NULL,
  updated_at timestamptz NOT NULL
);

INSERT INTO disputes (transaction_id, consumer_id, merchant_id, status, notes, created_at, updated_at)
SELECT g, (random() * 200000)::bigint, (random() * 5000)::bigint,
       CASE WHEN r < 0.10 THEN 'OPEN' WHEN r < 0.15 THEN 'WITH_MERCHANT'
            WHEN r < 0.30 THEN 'RESOLVED' ELSE 'CLOSED' END,
       'note ' || g, now() - random() * interval '365 days', now()
FROM (SELECT g, random() AS r FROM generate_series(1, :rows) g) s;

CREATE UNIQUE INDEX IF NOT EXISTS one_open_dispute ON disputes (consumer_id, transaction_id) WHERE status <> 'CLOSED';
ANALYZE disputes;
