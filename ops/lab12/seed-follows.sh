#!/usr/bin/env bash
# Seeds follows in Postgres, then exports CSVs for Neo4j under lab-data. Smaller run: USERS=20000 EDGES=250000.
set -euo pipefail
cd "$(dirname "$0")/../.."
DATA=/workspace/skadush/lab-data/lab12
USERS=${USERS:-1000000}
EDGES=${EDGES:-25000000}
DC="sudo docker --config /home/debian/.docker compose"
mkdir -p "$DATA/neo4j-import" "$DATA/neo4j-data"
$DC exec -T -e USERS="$USERS" -e EDGES="$EDGES" postgres psql -U app -d disputes -v ON_ERROR_STOP=1 < ops/lab12/seed-follows.sql
if [ "${EXPORT_CSV:-yes}" = yes ]; then
  (echo id; seq 1 "$USERS") > "$DATA/neo4j-import/users.csv"
  $DC exec -T postgres psql -U app -d disputes \
    -c "COPY (SELECT follower_id, followee_id FROM follows) TO STDOUT WITH CSV HEADER" > "$DATA/neo4j-import/follows.csv"
  cp ops/lab12/neo4j-load.cypher "$DATA/neo4j-import/load.cypher"
fi
