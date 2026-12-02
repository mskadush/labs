#!/usr/bin/env bash
# Lab 10 smoke without MinIO: ffmpeg renditions, SKIP LOCKED claim, reaper, and the service's
# post / webhook / retry-to-FAILED path. Needs `gradlew :service:installDist` and the compose postgres.
# BLOCKED until the minio image exists: presigned upload, the real webhook and the worker's S3 round trip.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
DC="sudo docker --config /home/debian/.docker compose"
TMP="$(mktemp -d)"
SQL_DB=lab10_smoke_sql
APP_DB=lab10_smoke_app
PORT=18080
APP_PID=""

pg() { local db=$1; shift; (cd "$ROOT" && $DC exec -T postgres psql -v ON_ERROR_STOP=1 -U app -d "$db" -qtAX "$@"); }
expect() { [ "$2" = "$3" ] || { echo "FAIL $1: got '$2', want '$3'"; exit 1; }; echo "ok   $1"; }
cleanup() {
  local rc=$?
  if [ "$rc" -ne 0 ] && [ -f "$TMP/service.log" ]; then
    echo "== service.log causes"; grep -E "Exception|Error" "$TMP/service.log" | head -10 || true
    echo "== service.log (tail)"; tail -60 "$TMP/service.log"
  fi
  [ -n "$APP_PID" ] && kill "$APP_PID" 2>/dev/null || true
  pg postgres -c "DROP DATABASE IF EXISTS $SQL_DB" -c "DROP DATABASE IF EXISTS $APP_DB" >/dev/null 2>&1 || true
  rm -rf "$TMP"
}
trap cleanup EXIT

echo "== ffmpeg renditions of a local sample"
ffmpeg -loglevel error -y -f lavfi -i testsrc=size=4000x3000 -frames:v 1 "$TMP/sample.jpg"
ffmpeg -loglevel error -y -i "$TMP/sample.jpg" -vf scale=640:-2 -map_metadata -1 -c:v libwebp -quality 80 "$TMP/w640.webp"
orig=$(stat -c %s "$TMP/sample.jpg"); w640=$(stat -c %s "$TMP/w640.webp")
echo "jpg $orig bytes, w640.webp $w640 bytes"
[ "$w640" -lt "$orig" ] || { echo "FAIL webp not smaller"; exit 1; }
ffmpeg -loglevel error -y -f lavfi -i testsrc=size=1280x720:rate=30 -f lavfi -i sine -t 3 -c:v libx264 -c:a aac "$TMP/sample.mp4"
(cd "$TMP" && ffmpeg -loglevel error -y -i sample.mp4 -vf scale=-2:240 -c:v libx264 -preset veryfast -crf 23 \
  -c:a aac -b:a 96k -hls_time 4 -hls_playlist_type vod -hls_segment_filename '240p_%03d.ts' 240p.m3u8)
[ -s "$TMP/240p.m3u8" ] && ls "$TMP"/240p_*.ts >/dev/null && echo "ok   240p HLS rung"
head -c 2000 /dev/urandom > "$TMP/bad.mp4"
if (cd "$TMP" && ffmpeg -loglevel error -y -i bad.mp4 -vf scale=-2:240 -c:v libx264 bad.m3u8) 2>/dev/null; then
  echo "FAIL corrupt input was accepted"; exit 1
fi
echo "ok   corrupt input fails"

echo "== postgres"
(cd "$ROOT" && $DC up -d --wait postgres)
pg postgres -c "DROP DATABASE IF EXISTS $SQL_DB" -c "CREATE DATABASE $SQL_DB" -c "DROP DATABASE IF EXISTS $APP_DB" -c "CREATE DATABASE $APP_DB"
pg $SQL_DB < "$ROOT/service/src/main/resources/db/migration/V1000__media.sql"

echo "== SKIP LOCKED: two claims in flight take different jobs"
pg $SQL_DB <<'SQL'
INSERT INTO posts (id, owner_id, kind, status, created_at)
SELECT gen_random_uuid(), 1, 'VIDEO', 'UPLOADED', now() FROM generate_series(1, 4);
INSERT INTO media_jobs (post_id, queue) SELECT id, 'videos' FROM posts;
SQL
CLAIM="UPDATE media_jobs SET status='RUNNING', locked_at=now(), attempts=attempts+1
WHERE id = (SELECT id FROM media_jobs WHERE queue='videos' AND status='QUEUED' ORDER BY id FOR UPDATE SKIP LOCKED LIMIT 1)
RETURNING id;"
( pg $SQL_DB > "$TMP/a.out" <<SQL
BEGIN;
$CLAIM
SELECT pg_sleep(4);
COMMIT;
SQL
) &
sleep 1.5
pg $SQL_DB -c "$CLAIM" > "$TMP/b.out"
wait
a=$(head -1 "$TMP/a.out"); b=$(head -1 "$TMP/b.out")
echo "session A claimed $a while session B claimed $b"
[ -n "$a" ] && [ -n "$b" ] && [ "$a" != "$b" ] && echo "ok   different jobs, no blocking" || { echo "FAIL"; exit 1; }

echo "== reaper: stale RUNNING -> QUEUED, or FAILED after 3 attempts"
pg $SQL_DB <<'SQL'
UPDATE media_jobs SET status='RUNNING', locked_at=now() - interval '10 min', attempts=1 WHERE id=1;
UPDATE media_jobs SET status='RUNNING', locked_at=now() - interval '10 min', attempts=3 WHERE id=2;
UPDATE media_jobs SET status='RUNNING', locked_at=now(), attempts=1 WHERE id=3;
SQL
pg $SQL_DB -c "WITH reaped AS (
  UPDATE media_jobs SET status = CASE WHEN attempts >= 3 THEN 'FAILED' ELSE 'QUEUED' END, locked_at = NULL
  WHERE status='RUNNING' AND locked_at < now() - make_interval(secs => 300) RETURNING post_id, status
), p AS (UPDATE posts SET status='FAILED' WHERE id IN (SELECT post_id FROM reaped WHERE status='FAILED'))
SELECT count(*) FROM reaped" > "$TMP/reaped"
expect "reaper touched two jobs" "$(cat "$TMP/reaped")" 2
expect "stale job with attempts left is QUEUED" "$(pg $SQL_DB -c "SELECT status FROM media_jobs WHERE id=1")" QUEUED
expect "stale job out of attempts is FAILED" "$(pg $SQL_DB -c "SELECT status FROM media_jobs WHERE id=2")" FAILED
expect "its post is FAILED" "$(pg $SQL_DB -c "SELECT p.status FROM posts p JOIN media_jobs j ON j.post_id=p.id WHERE j.id=2")" FAILED
expect "a fresh RUNNING job is left alone" "$(pg $SQL_DB -c "SELECT status FROM media_jobs WHERE id=3")" RUNNING

echo "== service: create post, webhook, retry to FAILED (MinIO is down)"
JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64 DB_PASSWORD=app MINIO_SECRET=minio123 \
  "$ROOT/service/build/install/service/bin/service" \
  "-P:db.url=jdbc:postgresql://localhost:5432/$APP_DB" "-P:ktor.deployment.port=$PORT" \
  "-P:media.worker.workDir=$TMP/work" > "$TMP/service.log" 2>&1 &
APP_PID=$!
for _ in $(seq 60); do curl -sf "localhost:$PORT/metrics" >/dev/null && break; sleep 1; done
curl -sf "localhost:$PORT/metrics" >/dev/null || { tail -30 "$TMP/service.log"; echo "FAIL service did not start"; exit 1; }
created=$(curl -sf -X POST "localhost:$PORT/posts" -d '{"kind":"IMAGE"}')
id=$(echo "$created" | jq -r .postId)
case "$(echo "$created" | jq -r .uploadUrl)" in
  "http://localhost:9000/media/uploads/$id?"*X-Amz-Signature=*) echo "ok   presigned URL is for localhost:9000" ;;
  *) echo "FAIL presigned URL: $created"; exit 1 ;;
esac
expect "new post is PENDING" "$(curl -sf "localhost:$PORT/posts/$id" | jq -r .status)" PENDING
event=$(jq -nc --arg k "uploads/$id" '{EventName:"s3:ObjectCreated:Put",Records:[{s3:{bucket:{name:"media"},object:{key:$k}}}]}')
hook() {
  local code
  code=$(curl -s -o "$TMP/hook.out" -w '%{http_code}' -X POST -H 'Content-Type: application/json' \
    -d "$event" "localhost:$PORT/hooks/s3")
  [ "$code" = 200 ] || { echo "FAIL $1 webhook: HTTP $code: $(cat "$TMP/hook.out")"; exit 1; }
  echo "ok   $1 webhook answered 200"
}
hook first
hook duplicate
expect "webhook queued exactly one job" "$(pg $APP_DB -c "SELECT count(*) FROM media_jobs")" 1
for _ in $(seq 90); do
  [ "$(pg $APP_DB -c "SELECT status FROM media_jobs")" = FAILED ] && break; sleep 1
done
expect "job ends FAILED" "$(pg $APP_DB -c "SELECT status FROM media_jobs")" FAILED
expect "after 3 attempts" "$(pg $APP_DB -c "SELECT attempts FROM media_jobs")" 3
expect "post is FAILED" "$(curl -sf "localhost:$PORT/posts/$id" | jq -r .status)" FAILED
curl -sf "localhost:$PORT/metrics" | grep -E '^media_jobs_total\{.*outcome="(retried|failed)"' || { echo "FAIL no media_jobs_total"; exit 1; }
curl -sf "localhost:$PORT/metrics" | grep -E '^media_jobs_queued' >/dev/null && echo "ok   media_jobs_queued exported"
echo "SMOKE OK (MinIO part blocked: image not on this box)"
