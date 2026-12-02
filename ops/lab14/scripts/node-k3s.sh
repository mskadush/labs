#!/usr/bin/env bash
# Run inside a k3s VM. First node: node-k3s.sh server        Second node: node-k3s.sh agent <server-ip> <token>
# K3S_VERSION: book says v1.31.x+k3s1, verify the patch at https://github.com/k3s-io/k3s/releases
set -euo pipefail
. "$(dirname "$0")/common.sh"
"$(dirname "$0")/node-docker.sh"      # Docker only to `docker save | k3s ctr images import`; k3s runs on containerd
ip=$(node_ip); iface=$(node_iface)
export INSTALL_K3S_VERSION=${K3S_VERSION:-v1.31.4+k3s1}
case "${1:?server|agent}" in
  server)
    curl -sfL https://get.k3s.io | INSTALL_K3S_EXEC="server --node-ip $ip --advertise-address $ip --flannel-iface $iface --write-kubeconfig-mode 644" sh -
    sudo k3s kubectl wait --for=condition=Ready node --all --timeout=120s
    sudo k3s kubectl label node "$(hostname)" role=data --overwrite
    echo "Join the second node with: node-k3s.sh agent $ip $(sudo cat /var/lib/rancher/k3s/server/node-token)"
    ;;
  agent)
    curl -sfL https://get.k3s.io | K3S_URL="https://${2:?server-ip}:6443" K3S_TOKEN="${3:?token}" \
      INSTALL_K3S_EXEC="agent --node-ip $ip --flannel-iface $iface" sh -
    ;;
esac
