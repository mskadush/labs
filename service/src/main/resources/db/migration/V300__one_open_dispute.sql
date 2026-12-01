-- Lab 3 fix A: at most one open dispute per consumer and transaction. The race tests and the k6 break drop it first.
CREATE UNIQUE INDEX IF NOT EXISTS one_open_dispute ON disputes (consumer_id, transaction_id) WHERE status <> 'CLOSED';
