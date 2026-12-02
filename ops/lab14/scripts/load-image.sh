#!/usr/bin/env bash
# Run on the Mac: load a locally built image into a VM (no registry in this lab).
#   load-image.sh <vm> <image> [docker|k3s]     e.g. load-image.sh swarm lab14-web:1 docker
# Do it for every node (swarm, swarm2) and for both lab14-web:1 and lab14-web:bad.
set -euo pipefail
vm=${1:?vm}; image=${2:?image}; kind=${3:-docker}
if [ "$kind" = k3s ]; then
  docker save "$image" | limactl shell "$vm" sudo k3s ctr images import -
else
  docker save "$image" | limactl shell "$vm" sudo docker load
fi
