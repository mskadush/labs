-- Lab 4 step 2: the stored tsvector column and its GIN index. The column is named `search` (Lab 5 leaves it out
-- of CDC). CONCURRENTLY cannot run in a transaction: feed this file to psql without --single-transaction.
ALTER TABLE disputes ADD COLUMN IF NOT EXISTS search tsvector
  GENERATED ALWAYS AS (to_tsvector('english', coalesce(notes, ''))) STORED;
CREATE INDEX CONCURRENTLY IF NOT EXISTS d_search ON disputes USING gin (search);
ANALYZE disputes;
SELECT pg_size_pretty(pg_relation_size('d_search')) AS d_search_size;
