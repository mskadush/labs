# Sourced by docker.sh, nomad.sh, k8s.sh.
here=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
prom=${PROM:-http://localhost:9090}
results=${RESULTS:-$here/results.csv}
aggressors="cpu cache mem disk"

usage() { echo "usage: $0 <6|7|8> <none|cpu|cache|mem|disk>   (6 = no isolation, 7 = CPU quota, 8 = pinned)" >&2; exit 2; }
check_args() { [[ "${1:-}" =~ ^[678]$ ]] && [[ "${2:-}" =~ ^(none|cpu|cache|mem|disk)$ ]] || usage; }

# run_k6 <exp> <aggressor>: 5 minutes of 100 req/s from a container pinned to the reserved core, then record p99.
run_k6() {
  local exp=$1 aggr=$2 t0 t1
  t0=$(date +%s)
  sudo docker run --rm --network host --cpuset-cpus "${RESERVED:-0}" -v "$here/../../../load:/scripts:ro" \
    -e EXP="$exp" -e AGGRESSOR="$aggr" -e TARGET=http://localhost:8080 \
    -e K6_PROMETHEUS_RW_SERVER_URL="$prom/api/v1/write" -e K6_PROMETHEUS_RW_TREND_STATS="p(95),p(99),avg" \
    grafana/k6:0.55.0 run -o experimental-prometheus-rw /scripts/lab14-victim.js
  t1=$(date +%s)
  record "$exp" "$aggr" $((t1 - t0 + 5)) "$t1"
}

# record <exp> <aggressor> <window seconds> <end epoch>: append max and mean of the victim's p99 (ms) to results.csv.
record() {
  local sel="{exp=\"$1\",aggressor=\"$2\"}" max avg
  max=$(curl -sG "$prom/api/v1/query" --data-urlencode "query=max_over_time(k6_http_req_duration_p99$sel[${3}s])" --data-urlencode "time=$4" | jq -r '.data.result[0].value[1] // "NaN"')
  avg=$(curl -sG "$prom/api/v1/query" --data-urlencode "query=avg_over_time(k6_http_req_duration_p99$sel[${3}s])" --data-urlencode "time=$4" | jq -r '.data.result[0].value[1] // "NaN"')
  [ -f "$results" ] || echo "exp,aggressor,p99_max_ms,p99_avg_ms" >"$results"
  echo "$1,$2,$max,$avg" | tee -a "$results"
}

# wait_web: block until the victim answers.
wait_web() { until curl -sf http://localhost:8080/actuator/health >/dev/null; do sleep 1; done; }
