#!/usr/bin/env bash
# Builds the lab11-go-ycsb image; Go stays off the host.
set -euo pipefail
sudo docker --config /home/debian/.docker build -t lab11-go-ycsb "$(dirname "$0")/go-ycsb"
