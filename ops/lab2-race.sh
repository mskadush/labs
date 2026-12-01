#!/usr/bin/env bash
# Stale write-back race on demand: a slow read (X-Slow) loads the old row, an update lands inside the delay,
# then the slow read puts the old row back. Prints what the next read returns.
# Usage: ops/lab2-race.sh [port] [id]   (redis mode prints STALE; versioned mode prints OK)
set -euo pipefail
port=${1:-18081}; id=${2:-$((1 + RANDOM % 1000))}; url="http://localhost:$port/disputes/$id"
post() { curl -s -X POST -H 'Content-Type: application/json' -d "{\"status\":\"$1\"}" "$url/status" > /dev/null; }
post OPEN                                        # the update evicts, so the cache is cold
curl -s -H 'X-Slow: 300' "$url" > /dev/null &    # reads OPEN, sleeps 300 ms before the cache put
sleep 0.1
post RESOLVED                                    # commits and evicts inside that window
wait
got=$(curl -s "$url" | sed 's/.*"status":"\([A-Z_]*\)".*/\1/')
if [ "$got" = RESOLVED ]; then echo "OK: read returns RESOLVED"; else echo "STALE: read returns $got, database has RESOLVED"; fi
