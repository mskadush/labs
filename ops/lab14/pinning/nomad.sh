#!/usr/bin/env bash
# Nomad: one run of experiment 6, 7 or 8. Prometheus, Grafana and cAdvisor still run from compose.yaml
# (docker compose up -d cadvisor prometheus grafana), the victim and aggressor run as Nomad jobs.
#   eval "$(./plan.sh)"; ./nomad.sh 8 cpu
# 7 needs AGGR_CPU_MHZ = 1.5 x the per-core MHz of the node (nomad node status -self -verbose | grep cpu.frequency).
set -euo pipefail
. "$(dirname "$0")/lib.sh"
check_args "$@"; exp=$1; aggr=$2
declare -A args=([cpu]='--cpu,4' [cache]='--matrix,4' [mem]='--vm,2,--vm-bytes,2G' [disk]='--hdd,2')
vars=(-var web_cores=0 -var web_cpu=2000 -var db_cores=0 -var db_cpu=1000)
avars=(-var cores=0 -var cpu=4000 -var hard_limit=false)
if [ "$exp" = 7 ]; then avars=(-var cores=0 -var "cpu=${AGGR_CPU_MHZ:?set AGGR_CPU_MHZ}" -var hard_limit=true); fi
if [ "$exp" = 8 ]; then
  vars=(-var web_cores=2 -var web_cpu=0 -var db_cores=2 -var db_cpu=0)
  avars=(-var cores=4 -var cpu=0 -var hard_limit=false)
fi
nomad job stop -purge aggressor >/dev/null 2>&1 || true
nomad job run "${vars[@]}" "$here/nomad/victim.nomad.hcl"
wait_web
if [ "$aggr" != none ]; then
  nomad job run "${avars[@]}" -var "args=$(printf '["%s","--timeout","6m"]' "${args[$aggr]//,/\",\"}")" "$here/nomad/aggressor.nomad.hcl"
  sleep 10
fi
run_k6 "$exp" "$aggr"
nomad job stop -purge aggressor >/dev/null 2>&1 || true
