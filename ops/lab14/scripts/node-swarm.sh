#!/usr/bin/env bash
# Run inside a Swarm VM. First node: node-swarm.sh init     Second node: node-swarm.sh join <manager-ip> <token>
set -euo pipefail
. "$(dirname "$0")/common.sh"
"$(dirname "$0")/node-docker.sh"
case "${1:?init|join}" in
  init)
    sudo docker swarm init --advertise-addr "$(node_ip)"
    sudo docker node update --label-add role=data "$(hostname)"
    echo "Join the second node with: node-swarm.sh join $(node_ip) $(sudo docker swarm join-token -q worker)"
    ;;
  join) sudo docker swarm join --token "${3:?token}" "${2:?manager-ip}:2377" ;;
esac
