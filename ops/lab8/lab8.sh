#!/bin/bash
# Lab 8 helper. Run from the repo root. DC overrides the compose command.
DC=${DC:-sudo docker --config /home/debian/.docker compose --profile lab8}
TOXI=${TOXI:-http://localhost:8474}
PSQL="$DC exec -T pg-primary psql -U app disputes"
case "$1" in
  up)   # start order from the book; the standby waits for the proxy
    $DC up -d pg-primary toxiproxy
    until curl -sf "$TOXI/version" >/dev/null; do sleep 1; done
    curl -s -X POST "$TOXI/proxies" -d '{"name":"pg","listen":"0.0.0.0:15432","upstream":"pg-primary:5432"}'
    echo
    until $DC exec -T pg-primary pg_isready -U app -d disputes >/dev/null; do sleep 1; done
    $DC up -d pg-standby
    for _ in $(seq 1 60); do
      [ -n "$($PSQL -qtAc "SELECT 1 FROM pg_stat_replication WHERE state='streaming'")" ] && break
      sleep 2
    done
    $PSQL -c "SELECT application_name, state, sync_state FROM pg_stat_replication;" ;;
  latency)  # latency on [ms-per-direction, default 12] | off
    if [ "$2" = on ]; then
      ms=${3:-12}
      for s in downstream upstream; do
        curl -s -X POST "$TOXI/proxies/pg/toxics" -d "{\"type\":\"latency\",\"stream\":\"$s\",\"attributes\":{\"latency\":$ms}}"; echo
      done
    else
      curl -s -X DELETE "$TOXI/proxies/pg/toxics/latency_downstream"
      curl -s -X DELETE "$TOXI/proxies/pg/toxics/latency_upstream"
    fi ;;
  sync)     # sync on | off
    if [ "$2" = on ]; then v="'standby1'"; else v="''"; fi
    $PSQL -c "ALTER SYSTEM SET synchronous_standby_names = $v;" -c "SELECT pg_reload_conf();"
    $PSQL -c "SELECT application_name, sync_state FROM pg_stat_replication;" ;;
  lag)
    $PSQL -c "SELECT application_name, sync_state, write_lag, flush_lag, replay_lag FROM pg_stat_replication;" ;;
  init) $DC exec -T pg-primary pgbench -i -s 10 -U app disputes ;;
  bench)    # bench [extra PGOPTIONS, e.g. "-c synchronous_commit=local"]; prints latency and tps
    $DC exec -T -e PGOPTIONS="$2" pg-primary pgbench -c 8 -j 4 -T 60 -P 5 -U app disputes \
      | tee /dev/stderr | grep -E "latency average|tps" ;;
  loss)     # insert until the primary dies; acked numbers go to acked.txt
    export PGPASSWORD=app; rm -f acked.txt
    for i in $(seq 1 1000000); do
      $DC exec -T pg-primary psql -U app disputes -qtc "INSERT INTO acks VALUES ($i)" || break
      echo "$i" >> acked.txt
    done
    echo "client stopped; last acked: $(tail -1 acked.txt)" ;;
  promote)  # after killing pg-primary: promote and compare
    $DC exec -T pg-standby psql -U app disputes -c "SELECT pg_promote();"
    sleep 3
    echo "last acked by client: $(tail -1 acked.txt)"
    $DC exec -T pg-standby psql -U app disputes -c "SELECT max(n) AS max_on_standby FROM acks;" ;;
  down) $DC down -v ;;
  *) echo "usage: $0 up|latency on [ms]|latency off|sync on|sync off|lag|init|bench [PGOPTIONS]|loss|promote|down"; exit 2 ;;
esac
