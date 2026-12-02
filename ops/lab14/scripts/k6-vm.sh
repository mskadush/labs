#!/usr/bin/env bash
# Run inside a VM: k6 in a host-network container, writing to the VM's Prometheus on :9090.
#   k6-vm.sh <swarm|nomad|k3s> [lab14.js|lab14-victim.js] [extra k6 args]
# The target is the same shape on every engine: Swarm routing mesh :8080, Traefik on Nomad :8080, k3s Traefik ingress :80.
set -euo pipefail
tool=${1:?swarm|nomad|k3s}; script=${2:-lab14.js}; shift $(( $# > 1 ? 2 : 1 )) || true
repo=$(cd "$(dirname "$0")/../../.." && pwd)
case $tool in k3s) target=http://localhost:80 ;; *) target=http://localhost:8080 ;; esac
exec sudo docker run --rm --network host -v "$repo/load:/scripts:ro" \
  -e TARGET="${TARGET:-$target}" -e RATE="${RATE:-100}" -e DURATION="${DURATION:-3m}" \
  -e K6_PROMETHEUS_RW_SERVER_URL=http://localhost:9090/api/v1/write \
  -e K6_PROMETHEUS_RW_TREND_STATS="p(95),p(99),avg" \
  grafana/k6:0.55.0 run -o experimental-prometheus-rw --tag engine="$tool" "$@" "/scripts/$script"
