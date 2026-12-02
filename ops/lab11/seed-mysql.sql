SET SESSION cte_max_recursion_depth = 1000000;
INSERT INTO disputes (id, transaction_id, consumer_id, merchant_id, status, notes, created_at, updated_at)
WITH RECURSIVE s(g) AS (SELECT 1 UNION ALL SELECT g + 1 FROM s WHERE g < 100000)
SELECT g, g, FLOOR(RAND() * 200000), FLOOR(RAND() * 5000),
       CASE WHEN r < 0.10 THEN 'OPEN' WHEN r < 0.15 THEN 'WITH_MERCHANT' WHEN r < 0.30 THEN 'RESOLVED' ELSE 'CLOSED' END,
       CONCAT('note ', g), NOW(6) - INTERVAL FLOOR(RAND() * 365 * 86400) SECOND, NOW(6)
FROM (SELECT g, RAND() AS r FROM s) t;
