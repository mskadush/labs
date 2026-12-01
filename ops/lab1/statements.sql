SELECT left(query, 60), calls, round(mean_exec_time::numeric, 2) AS ms, shared_blks_hit + shared_blks_read AS blocks
FROM pg_stat_statements ORDER BY total_exec_time DESC LIMIT 5;
