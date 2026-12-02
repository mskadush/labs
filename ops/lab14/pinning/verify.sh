#!/usr/bin/env bash
# Show where each running container really runs: the cpuset the kernel enforces and the CFS quota.
# Pinning only counts if these differ per workload (and, on Nomad, are whole physical cores: compare with `lscpu -e`).
for c in $(sudo docker ps -q); do
  printf '%-40s ' "$(sudo docker inspect -f '{{.Name}}' "$c")"
  sudo docker exec "$c" sh -c 'echo cpuset=$(cat /sys/fs/cgroup/cpuset.cpus.effective 2>/dev/null) quota="$(cat /sys/fs/cgroup/cpu.max 2>/dev/null)"' 2>/dev/null || echo "(no shell)"
done
