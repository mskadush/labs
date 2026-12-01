-- Back to "no index": drops every Lab 1 experiment index and clears the statement stats.
DROP INDEX IF EXISTS d_wrong;
DROP INDEX IF EXISTS d_msd;
DROP INDEX IF EXISTS d_open;
DROP INDEX IF EXISTS one_open_dispute;
SELECT pg_stat_statements_reset();
