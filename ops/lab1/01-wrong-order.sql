-- Wrong order. Run each statement on its own (CONCURRENTLY cannot sit in a transaction block: psql -f is fine).
CREATE INDEX CONCURRENTLY d_wrong ON disputes (created_at, merchant_id, status);
