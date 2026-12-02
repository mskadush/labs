#!/usr/bin/env bash
# 12e smoke: Scylla timelines, fan-out on write and the hybrid, on a small follow graph.
set -euo pipefail
cd "$(dirname "$0")/../.."
source ops/lab12/smoke-lib.sh
cleanup() { stop_service; dc --profile lab12e down -v; wipe_dir "$DATA/scylla" commitlog; }
trap cleanup EXIT

wipe_dir "$DATA/scylla" commitlog
dc --profile lab12e up -d postgres scylla
until_ok 60 dc exec -T postgres pg_isready -U app -d disputes
until_ok 240 dc exec -T scylla cqlsh -e 'DESCRIBE KEYSPACES'
start_service
USERS=20000 EDGES=250000 EXPORT_CSV=no ops/lab12/seed-follows.sh
CELEB=$(pg_sql "SELECT followee_id FROM follows GROUP BY 1 ORDER BY count(*) DESC LIMIT 1")
ORD=$(pg_sql "SELECT followee_id FROM follows GROUP BY 1 HAVING count(*) BETWEEN 3 AND 50 LIMIT 1")
CF=$(pg_sql "SELECT follower_id FROM follows WHERE followee_id = $CELEB LIMIT 1")
OF=$(pg_sql "SELECT follower_id FROM follows WHERE followee_id = $ORD LIMIT 1")
check "celebrity set not empty" test "$(curl -fs -X POST 'localhost:8080/lab12/e/celebrities/refresh?threshold=2000' | jget celebrities)" -ge 1
# Warm-up: the first call opens the session and creates the schema, which would swamp the timing.
curl -fs -X POST "localhost:8080/lab12/e/post/$ORD?mode=fanout&maxRows=1" >/dev/null
R=$(curl -fs -X POST "localhost:8080/lab12/e/post/$ORD?mode=fanout")
check "ordinary author fans out ($R)" test "$(echo "$R" | jget rows)" -gt 0
check "follower sees the post" bash -c "curl -fs 'localhost:8080/lab12/e/feed/$OF?mode=fanout' | grep -q '\"authorId\":$ORD'"
R=$(curl -fs -X POST "localhost:8080/lab12/e/post/$CELEB?mode=fanout&maxRows=3000")
check "celebrity fan-out writes rows ($R)" test "$(echo "$R" | jget rows)" = 3000
R=$(curl -fs -X POST "localhost:8080/lab12/e/post/$CELEB?mode=hybrid")
check "hybrid skips fan-out ($R)" test "$(echo "$R" | jget fannedOut)" = False
check "hybrid read merges the celebrity post" bash -c "curl -fs 'localhost:8080/lab12/e/feed/$CF?mode=hybrid' | grep -q '\"authorId\":$CELEB'"
check "rows metric present" metric_present lab12_feed_rows_written_total
check "fan-out timer present" metric_present lab12_fanout_seconds_count
echo "SMOKE 12e OK"
