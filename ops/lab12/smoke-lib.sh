# Sourced by smoke-12c.sh to smoke-12f.sh. Assumes `./gradlew :service:installDist` has run.
DC="sudo docker --config /home/debian/.docker compose"
DATA=/workspace/skadush/lab-data/lab12
SVC_LOG=$(mktemp)
SVC=""

dc() { $DC "$@"; }

# wipe_dir <dir> <marker>: empties a data dir, but only if it is empty or holds that engine's marker.
wipe_dir() {
  local dir=$1 marker=$2
  sudo mkdir -p "$dir"
  if [ -z "$(sudo ls -A "$dir")" ]; then return 0; fi
  if sudo test -e "$dir/$marker"; then
    sudo find "$dir" -mindepth 1 -delete
  else
    echo "refusing to empty $dir: marker $marker not found" >&2
    return 1
  fi
}

start_service() {
  DB_PASSWORD=app service/build/install/service/bin/service >"$SVC_LOG" 2>&1 &
  SVC=$!
  for _ in $(seq 60); do
    curl -fs localhost:8080/ping >/dev/null && return 0
    kill -0 "$SVC" || { tail -30 "$SVC_LOG"; return 1; }
    sleep 2
  done
  tail -30 "$SVC_LOG"; return 1
}

stop_service() { if [ -n "$SVC" ]; then kill "$SVC" 2>/dev/null || true; fi; }

# jget <key>: reads one top-level key from JSON on stdin.
jget() { python3 -I -c 'import sys, json; print(json.load(sys.stdin)[sys.argv[1]])' "$1"; }

# until_ok <seconds> <command...>: retries the command every 3 s until it succeeds.
until_ok() {
  local limit=$1; shift
  local end=$((SECONDS + limit))
  until "$@" >/dev/null 2>&1; do
    [ "$SECONDS" -lt "$end" ] || { echo "timed out: $*" >&2; return 1; }
    sleep 3
  done
}

# check <message> <command...>: runs a test and names it on failure.
check() {
  local msg=$1; shift
  "$@" || { echo "FAILED: $msg" >&2; return 1; }
  echo "ok: $msg"
}

metric_present() { curl -fs localhost:8080/metrics | grep -q "^$1"; }
pg_sql() { dc exec -T postgres psql -U app -d disputes -At -c "$1"; }

# dump_c: evidence for a failed 12c smoke; the trap runs it before `down -v` removes the containers.
dump_c() {
  echo "=== counts"; curl -s localhost:8080/lab12/c/counts || true; echo
  echo "=== connector"; curl -s localhost:18083/connectors/pg-disputes/status || true; echo
  echo "=== topics"; dc exec -T kafka /opt/kafka/bin/kafka-topics.sh --bootstrap-server localhost:19092 --list || true
  echo "=== topic offsets"; dc exec -T kafka /opt/kafka/bin/kafka-get-offsets.sh --bootstrap-server localhost:19092 --topic lab.public.disputes || true
  echo "=== clickhouse tables"; curl -s -u lab:lab localhost:18123/ --data-binary 'SHOW TABLES' || true
  echo "=== clickhouse kafka consumers"
  curl -s -u lab:lab localhost:18123/ --data-binary 'SELECT table, assignments.topic, assignments.current_offset, last_exception FROM system.kafka_consumers FORMAT Vertical' || true
  echo "=== logs"; dc logs --tail 50 connect clickhouse || true
  echo "=== service log"; tail -30 "$SVC_LOG" || true
}

# topic_rows: total messages across the partitions of the Debezium topic (0 when it does not exist yet).
topic_rows() {
  dc exec -T kafka /opt/kafka/bin/kafka-get-offsets.sh --bootstrap-server localhost:19092 --topic lab.public.disputes 2>/dev/null |
    awk -F: '{n += $3} END {print n + 0}'
}
