-- Leftmost prefix: with only d_msd in place the planner should ignore it for this.
EXPLAIN (ANALYZE, BUFFERS) SELECT count(*) FROM disputes WHERE created_at >= now() - interval '30 days';
