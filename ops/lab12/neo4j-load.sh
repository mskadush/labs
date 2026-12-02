#!/usr/bin/env bash
# Loads the CSVs written by seed-follows.sh into Neo4j with LOAD CSV (the slow part: expect a long run at 20M edges).
set -euo pipefail
DC="sudo docker --config /home/debian/.docker compose"
$DC exec -T neo4j cypher-shell -u neo4j -p "${NEO4J_PASSWORD:-labs-neo4j}" -f /var/lib/neo4j/import/load.cypher
