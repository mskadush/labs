#!/usr/bin/env bash
# Create and start one Lima VM for an orchestrator: vm-create.sh <swarm|nomad|k3s> [name]   (name defaults to the tool)
# The second node of experiment 4 is `vm-create.sh swarm swarm2`.
set -euo pipefail
tool=${1:?swarm|nomad|k3s}; name=${2:-$tool}
here=$(cd "$(dirname "$0")/.." && pwd)
limactl create --name="$name" "$here/lima/$tool.yaml"
limactl start "$name"
