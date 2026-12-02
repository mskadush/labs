INSERT INTO disputes (id, transaction_id, consumer_id, merchant_id, status, notes, created_at, updated_at)
SELECT g, g, (random() * 200000)::INT8, (random() * 5000)::INT8,
       CASE WHEN r < 0.10 THEN 'OPEN' WHEN r < 0.15 THEN 'WITH_MERCHANT' WHEN r < 0.30 THEN 'RESOLVED' ELSE 'CLOSED' END,
       'note ' || g::STRING, now() - random() * interval '365 days', now()
FROM (SELECT g, random() AS r FROM generate_series(1, 100000) AS g) s;
