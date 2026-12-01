-- The Lab 1 query on a real merchant. Pass a merchant id: psql -v m=1234 -f explain.sql
EXPLAIN (ANALYZE, BUFFERS)
SELECT id, consumer_id, status, created_at
FROM disputes
WHERE merchant_id = :m AND status = 'OPEN' AND created_at >= now() - interval '30 days' AND created_at < now()
ORDER BY created_at
LIMIT 50;
