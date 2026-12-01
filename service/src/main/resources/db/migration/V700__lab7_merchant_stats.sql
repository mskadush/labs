-- Lab 7 hot-row part, single Postgres only. merchants is created here if no earlier lab did.
CREATE TABLE IF NOT EXISTS merchants (id bigint PRIMARY KEY, name text NOT NULL DEFAULT '');
INSERT INTO merchants (id, name) SELECT g, 'merchant ' || g FROM generate_series(0, 5000) g ON CONFLICT DO NOTHING;

CREATE TABLE merchant_stats (merchant_id bigint PRIMARY KEY, open_count bigint NOT NULL DEFAULT 0);
INSERT INTO merchant_stats SELECT id, 0 FROM merchants;

CREATE TABLE merchant_stats_slots (
  merchant_id bigint NOT NULL,
  slot int NOT NULL,
  n bigint NOT NULL DEFAULT 0,
  PRIMARY KEY (merchant_id, slot)
);
