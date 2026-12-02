#!/usr/bin/env bash
# Homelab node: k3s with the static CPU manager, core 0 (both threads) reserved for the OS.
#   eval "$(./plan.sh)"; ./k3s-install.sh
# full-pcpus-only makes the manager hand out whole physical cores (both hyperthreads) only.
# Changing the policy on an existing node: delete /var/lib/kubelet/cpu_manager_state and restart k3s.
set -euo pipefail
: "${RESERVED:?run: eval \"\$(./plan.sh)\"}"
sudo systemctl stop k3s 2>/dev/null || true
sudo rm -f /var/lib/kubelet/cpu_manager_state /var/lib/rancher/k3s/agent/kubelet/cpu_manager_state
curl -sfL https://get.k3s.io | INSTALL_K3S_VERSION="${K3S_VERSION:-v1.31.4+k3s1}" sh -s - \
  --write-kubeconfig-mode 644 \
  --kubelet-arg=cpu-manager-policy=static \
  --kubelet-arg=cpu-manager-policy-options=full-pcpus-only=true \
  --kubelet-arg="reserved-cpus=$RESERVED"
