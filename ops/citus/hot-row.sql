-- Run on the base Postgres. Waiting sessions during a hot-row run (add \watch 2):
SELECT wait_event_type, wait_event, count(*) FROM pg_stat_activity
WHERE datname = 'disputes' GROUP BY 1, 2 ORDER BY 3 DESC;
