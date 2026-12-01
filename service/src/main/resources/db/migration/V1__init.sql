CREATE TABLE transactions (
  id bigserial PRIMARY KEY,
  consumer_id bigint NOT NULL,
  merchant_id bigint NOT NULL,
  amount_cents bigint NOT NULL,
  created_at timestamptz NOT NULL DEFAULT now()
);
CREATE TABLE disputes (
  id bigserial PRIMARY KEY,
  transaction_id bigint NOT NULL REFERENCES transactions,
  consumer_id bigint NOT NULL,
  merchant_id bigint NOT NULL,          -- copied from the transaction so Lab 1 can index it
  status text NOT NULL,                 -- OPEN, WITH_MERCHANT, RESOLVED, CLOSED
  notes text,
  version int NOT NULL DEFAULT 0,
  created_at timestamptz NOT NULL,
  updated_at timestamptz NOT NULL
);
CREATE TABLE dispute_events (
  id bigserial PRIMARY KEY,
  dispute_id bigint NOT NULL REFERENCES disputes,
  type text NOT NULL,
  actor text NOT NULL,
  at timestamptz NOT NULL DEFAULT now(),
  payload jsonb
);
