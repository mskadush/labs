INSERT INTO transactions (consumer_id, merchant_id, amount_cents, created_at)
SELECT (random() * 200000)::bigint, (random() * 5000)::bigint,
       (random() * 100000)::bigint, now() - random() * interval '365 days'
FROM generate_series(1, 2000000);

INSERT INTO disputes (transaction_id, consumer_id, merchant_id, status, notes, created_at, updated_at)
SELECT t.id, t.consumer_id, t.merchant_id,
       CASE WHEN r < 0.10 THEN 'OPEN' WHEN r < 0.15 THEN 'WITH_MERCHANT'
            WHEN r < 0.30 THEN 'RESOLVED' ELSE 'CLOSED' END,
       'note ' || t.id, t.created_at, t.created_at
FROM (SELECT *, random() AS r FROM transactions WHERE random() < 0.5) t;

ANALYZE;
