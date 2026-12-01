-- Partial index; then compare sizes. The planner should prefer d_open for status = 'OPEN' queries.
CREATE INDEX CONCURRENTLY d_open ON disputes (merchant_id, status, created_at) WHERE status <> 'CLOSED';
\di+ d_*
