#!/usr/bin/env bash
# Lab 13 smoke: wiring, edge config, HAProxy failover timing; MISS then HIT when the MinIO image exists.
set -euo pipefail
cd "$(dirname "$0")/../.."
DC="sudo docker --config /home/debian/.docker compose --profile lab13"
trap '$DC down -t 2 >/dev/null 2>&1 || true' EXIT
fetch_ms() { # container url -> milliseconds, fails on non-2xx
  local t0 t1; t0=$(date +%s%N)
  $DC exec -T "$1" wget -qO /dev/null "$2"
  t1=$(date +%s%N); echo $(( (t1 - t0) / 1000000 ))
}
$DC config -q
$DC up -d --no-deps toxiproxy
sleep 2
ops/lab13/wire-toxiproxy.sh
$DC up -d --no-deps --wait edge-cpt edge-lag edge-sao
for e in edge-cpt edge-lag edge-sao; do
  $DC exec -T $e wget -qO /dev/null http://127.0.0.1/healthz && echo "$e healthz ok"
done
$DC exec -T edge-sao grep -E "proxy_pass http://toxiproxy:20003|add_header X-Edge sao|proxy_cache_lock on|listen \[::\]:80" /etc/nginx/conf.d/default.conf | wc -l | grep -qx 4
echo "edge-sao conf ok"
$DC up -d --no-deps --wait lb-sao
sleep 2
fetch_ms edge-lag http://lb-sao/healthz >/dev/null   # warm up
sao=$(fetch_ms edge-lag http://lb-sao/healthz); echo "via sao: ${sao} ms"
$DC stop -t 2 edge-sao >/dev/null
sleep 4
cpt=$(fetch_ms edge-lag http://lb-sao/healthz); echo "via backup (cpt, 150 ms link): ${cpt} ms"
[ "$cpt" -gt "$sao" ] || { echo "SMOKE FAIL: backup not slower than sao"; exit 1; }
$DC start edge-sao >/dev/null
echo "failover ok"
if sudo docker image inspect minio/minio:RELEASE.2024-10-13T13-34-11Z >/dev/null 2>&1; then
  mkdir -p /workspace/skadush/lab-data/lab10/minio
  $DC up -d --no-deps minio
  sleep 5
  mc() { $DC exec -T minio mc "$@"; }
  mc alias set local http://localhost:9000 minio minio123 >/dev/null
  mc mb --ignore-existing local/media >/dev/null
  mc anonymous set download local/media >/dev/null
  echo smoke | mc pipe local/media/smoke13/w640.webp
  $DC up -d --no-deps --wait edge-sao
  first=$($DC exec -T edge-sao wget -S -qO /dev/null http://127.0.0.1/media/smoke13/w640.webp 2>&1 | grep -i x-cache)
  second=$($DC exec -T edge-sao wget -S -qO /dev/null http://127.0.0.1/media/smoke13/w640.webp 2>&1 | grep -i x-cache)
  echo "$first / $second"
  grep -qi MISS <<<"$first" && grep -qi HIT <<<"$second" || { echo "SMOKE FAIL: expected MISS then HIT"; exit 1; }
  mc rm local/media/smoke13/w640.webp >/dev/null
  echo "SMOKE OK"
else
  echo "SMOKE OK (MinIO part blocked)"
fi
