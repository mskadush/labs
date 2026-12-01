-- After starting citus-w3: sudo docker compose --profile lab7 --profile lab7-grow up -d
SELECT citus_add_node('citus-w3', 5432);
SELECT citus_rebalance_start();
-- Poll: SELECT * FROM citus_rebalance_status();
