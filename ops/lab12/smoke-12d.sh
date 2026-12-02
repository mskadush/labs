#!/usr/bin/env bash
# 12d smoke: small follow graph in Postgres and Neo4j; both must agree on the 3-hop reach.
set -euo pipefail
cd "$(dirname "$0")/../.."
source ops/lab12/smoke-lib.sh
cleanup() { stop_service; dc --profile lab12d down -v; wipe_dir "$DATA/neo4j-import" users.csv; wipe_dir "$DATA/neo4j-data" databases; }
trap cleanup EXIT

mkdir -p "$DATA/neo4j-import"
wipe_dir "$DATA/neo4j-import" users.csv
wipe_dir "$DATA/neo4j-data" databases
dc up -d postgres
until_ok 60 dc exec -T postgres pg_isready -U app -d disputes
start_service
USERS=20000 EDGES=250000 ops/lab12/seed-follows.sh
dc --profile lab12d up -d neo4j
until_ok 180 dc exec -T neo4j cypher-shell -u neo4j -p labs-neo4j 'RETURN 1'
ops/lab12/neo4j-load.sh
USER_ID=5000
check "hop1 answers" curl -fs localhost:8080/lab12/d/hop1/$USER_ID
PG=$(curl -fs "localhost:8080/lab12/d/reach/$USER_ID?store=pg&hops=3&timeout=60")
NEO=$(curl -fs "localhost:8080/lab12/d/reach/$USER_ID?store=neo4j&hops=3&timeout=60")
check "pg did not time out" test "$(echo "$PG" | jget timedOut)" = False
check "neo4j did not time out" test "$(echo "$NEO" | jget timedOut)" = False
check "pg and neo4j agree ($PG vs $NEO)" test "$(echo "$PG" | jget reach)" = "$(echo "$NEO" | jget reach)"
check "metric present" metric_present lab12_query_seconds_count
echo "SMOKE 12d OK"
