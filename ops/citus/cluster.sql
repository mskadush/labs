SELECT citus_set_coordinator_host('citus-coord', 5432);
SELECT citus_add_node('citus-w1', 5432);
SELECT citus_add_node('citus-w2', 5432);
SELECT * FROM citus_get_active_worker_nodes();
