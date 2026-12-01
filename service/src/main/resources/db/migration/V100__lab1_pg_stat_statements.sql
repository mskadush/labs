-- Lab 1: the book's "once, in psql" step. Needs shared_preload_libraries=pg_stat_statements (set in compose.yaml).
-- The indexes are NOT created here: the experiments create and drop them by hand (ops/lab1/*.sql).
CREATE EXTENSION IF NOT EXISTS pg_stat_statements;
