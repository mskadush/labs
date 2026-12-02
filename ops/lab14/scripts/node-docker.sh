#!/usr/bin/env bash
# Run inside a VM: Docker Engine plus jq and curl (Swarm and Nomad both need Docker; k3s uses it only to load images).
set -euo pipefail
sudo apt-get update -qq
sudo apt-get install -y -qq curl jq ca-certificates
command -v docker >/dev/null || curl -fsSL https://get.docker.com | sudo sh
sudo usermod -aG docker "$USER" || true
sudo docker version --format '{{.Server.Version}}'
