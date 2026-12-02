#!/usr/bin/env bash
# Seeds post_vectors in the pgvector container. Smaller run: POSTS=20000. Data lives under lab-data (see compose).
set -euo pipefail
cd "$(dirname "$0")/../.."
DC="sudo docker --config /home/debian/.docker compose"
$DC exec -T -e POSTS="${POSTS:-1000000}" pgvector psql -U app -d vectors -v ON_ERROR_STOP=1 < ops/lab12/seed-vectors.sql
