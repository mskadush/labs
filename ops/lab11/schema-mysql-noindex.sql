-- The MySQL schema without the one-open key, so the bulk load runs before it is built.
CREATE TABLE IF NOT EXISTS disputes (
  id bigint NOT NULL AUTO_INCREMENT PRIMARY KEY,
  transaction_id bigint NOT NULL,
  consumer_id bigint NOT NULL,
  merchant_id bigint NOT NULL,
  status varchar(20) NOT NULL,
  notes text,
  version int NOT NULL DEFAULT 0,
  created_at datetime(6) NOT NULL,
  updated_at datetime(6) NOT NULL,
  open_flag tinyint GENERATED ALWAYS AS (IF(status <> 'CLOSED', 1, NULL)) STORED
);
