#!/usr/bin/env bash
# Lab 13: one Toxiproxy proxy per link, each with a downstream latency toxic. Idempotent: re-run to reset.
set -euo pipefail
T=${TOXIPROXY:-localhost:8474}/proxies
for p in "origin-cpt 20001 minio:9000 2" "origin-lag 20002 minio:9000 80" \
         "origin-sao 20003 minio:9000 150" "sao-to-cpt 21080 edge-cpt:80 150"; do
  set -- $p
  curl -s -X DELETE "$T/$1" >/dev/null || true
  curl -sf -X POST "$T" -d "{\"name\":\"$1\",\"listen\":\"0.0.0.0:$2\",\"upstream\":\"$3\"}" >/dev/null
  curl -sf -X POST "$T/$1/toxics" -d "{\"type\":\"latency\",\"stream\":\"downstream\",\"attributes\":{\"latency\":$4}}" >/dev/null
  echo "$1 :$2 -> $3 +$4 ms"
done
