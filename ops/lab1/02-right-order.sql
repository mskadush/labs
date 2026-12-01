-- Right order.
DROP INDEX IF EXISTS d_wrong;
CREATE INDEX CONCURRENTLY d_msd ON disputes (merchant_id, status, created_at);
