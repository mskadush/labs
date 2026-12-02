-- 50 random centres in [-1, 1]^384; each post is a centre plus noise, so real neighbours exist.
\set posts `echo "${POSTS:-1000000}"`
TRUNCATE post_vectors;
DROP TABLE IF EXISTS centres;
CREATE TABLE centres AS
SELECT g AS id, (SELECT array_agg(random() * 2 - 1 ORDER BY i) FROM generate_series(1, 384) i WHERE g > 0) AS c
FROM generate_series(1, 50) g;
INSERT INTO post_vectors
SELECT p, (SELECT array_agg(ce.c[i] + (random() - 0.5) * 0.3 ORDER BY i) FROM generate_series(1, 384) i)::real[]::vector(384)
FROM generate_series(1, :posts) p JOIN centres ce ON ce.id = 1 + (p % 50);
ANALYZE post_vectors;
SELECT count(*) FROM post_vectors;
