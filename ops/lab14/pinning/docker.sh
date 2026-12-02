#!/usr/bin/env bash
# Plain Docker / Compose: one run of experiment 6, 7 or 8 against one aggressor, recorded in results.csv.
#   eval "$(./plan.sh)"; ./docker.sh 8 cpu
set -euo pipefail
. "$(dirname "$0")/lib.sh"
check_args "$@"; exp=$1; aggr=$2
files=(-f "$here/compose.yaml")
[ "$exp" = 7 ] && files+=(-f "$here/compose.quota.yaml")
[ "$exp" = 8 ] && files+=(-f "$here/compose.pinned.yaml")
dc() { sudo -E docker --config "${DOCKER_CONFIG:-$HOME/.docker}" compose "${files[@]}" --profile aggressors "$@"; }
dc up -d --force-recreate postgres web cadvisor prometheus grafana
wait_web
[ "$aggr" = none ] || { dc up -d --force-recreate "stress-$aggr"; sleep 10; }
run_k6 "$exp" "$aggr"
[ "$aggr" = none ] || dc rm -sf "stress-$aggr"
