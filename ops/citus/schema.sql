-- Keys carry consumer_id: each node checks uniqueness only inside its own shards.
CREATE TABLE merchants (id bigint PRIMARY KEY, name text NOT NULL DEFAULT '');
CREATE TABLE transactions (
  id bigserial,
  consumer_id bigint NOT NULL,
  merchant_id bigint NOT NULL,
  amount_cents bigint NOT NULL,
  created_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (consumer_id, id)
);
CREATE TABLE disputes (
  id bigserial,
  transaction_id bigint NOT NULL,
  consumer_id bigint NOT NULL,
  merchant_id bigint NOT NULL,
  status text NOT NULL,
  notes text,
  version int NOT NULL DEFAULT 0,
  created_at timestamptz NOT NULL,
  updated_at timestamptz NOT NULL,
  intake_ref text,
  PRIMARY KEY (consumer_id, id)
);
CREATE TABLE dispute_events (
  id bigserial,
  consumer_id bigint NOT NULL,
  dispute_id bigint NOT NULL,
  type text NOT NULL,
  actor text NOT NULL,
  at timestamptz NOT NULL DEFAULT now(),
  payload jsonb,
  PRIMARY KEY (consumer_id, id)
);

SELECT create_reference_table('merchants');
SELECT create_distributed_table('transactions', 'consumer_id');
SELECT create_distributed_table('disputes', 'consumer_id', colocate_with => 'transactions');
SELECT create_distributed_table('dispute_events', 'consumer_id', colocate_with => 'disputes');

-- Foreign keys go on after distribution; they must include the shard key.
ALTER TABLE disputes ADD FOREIGN KEY (consumer_id, transaction_id) REFERENCES transactions (consumer_id, id);
ALTER TABLE dispute_events ADD FOREIGN KEY (consumer_id, dispute_id) REFERENCES disputes (consumer_id, id);

INSERT INTO merchants (id, name) SELECT g, 'merchant ' || g FROM generate_series(0, 5000) g;
