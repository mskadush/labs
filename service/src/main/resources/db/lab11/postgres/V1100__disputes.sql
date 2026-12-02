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
CREATE UNIQUE INDEX IF NOT EXISTS one_open_dispute ON disputes (consumer_id, transaction_id) WHERE status <> 'CLOSED'
