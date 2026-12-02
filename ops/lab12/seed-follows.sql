-- Skewed: followee = 1 + 1e6 * u^5, so the lowest ids collect most edges (account 1 reaches about a million).
\set users `echo "${USERS:-1000000}"`
\set edges `echo "${EDGES:-25000000}"`
SET work_mem = '512MB';
TRUNCATE follows;
ALTER TABLE follows DROP CONSTRAINT IF EXISTS follows_pkey;
DROP INDEX IF EXISTS follows_followee_idx;
INSERT INTO follows
SELECT DISTINCT follower_id, followee_id FROM (
  SELECT 1 + floor(random() * :users)::bigint AS follower_id,
         1 + floor(:users * power(random(), 5))::bigint AS followee_id
  FROM generate_series(1, :edges)
) g WHERE follower_id <> followee_id;
ALTER TABLE follows ADD PRIMARY KEY (follower_id, followee_id);
CREATE INDEX follows_followee_idx ON follows (followee_id, follower_id);
ANALYZE follows;
SELECT count(*) AS edges, (SELECT count(*) FROM follows WHERE followee_id = 1) AS followers_of_1 FROM follows;
