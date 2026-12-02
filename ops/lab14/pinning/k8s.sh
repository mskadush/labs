#!/usr/bin/env bash
# k3s: one run of experiment 6, 7 or 8. Needs k3s started with the static CPU manager (k3s-install.sh) and
# lab14-web:1 imported into containerd. Prometheus, Grafana and cAdvisor run from compose.yaml + compose.k3s.yaml.
#   eval "$(./plan.sh)"; ./k8s.sh 8 cpu
set -euo pipefail
. "$(dirname "$0")/lib.sh"
check_args "$@"; exp=$1; aggr=$2
k() { sudo k3s kubectl "$@"; }
declare -A args=([cpu]='"--cpu","4"' [cache]='"--matrix","4"' [mem]='"--vm","2","--vm-bytes","2G"' [disk]='"--hdd","2"')
# Resources per mode. Victim: Burstable (requests only) in 6 and 7, Guaranteed with whole CPUs in 8. Aggressor: 6 none, 7 Guaranteed but fractional CPU (1500m), so a CFS quota and no exclusive cores.
# 8: 2 CPUs = one physical core with full-pcpus-only, so the static policy gives exclusive cores.
res() { # cpu memory
  if [ "$exp" != 8 ]; then echo "requests: { cpu: 100m, memory: $2 }"; else echo "requests: { cpu: $1, memory: $2 }, limits: { cpu: $1, memory: $2 }"; fi
}
web=$(res 2 1Gi); db=$(res 2 1Gi); aggr_res="{}"
[ "$exp" = 7 ] && aggr_res="{ requests: { cpu: 1500m, memory: 3Gi }, limits: { cpu: 1500m, memory: 3Gi } }"
[ "$exp" = 8 ] && aggr_res="{ requests: { cpu: 4, memory: 3Gi }, limits: { cpu: 4, memory: 3Gi } }"
k delete pod aggressor --ignore-not-found --wait=true >/dev/null
k delete deploy victim-web victim-postgres --ignore-not-found --wait=true >/dev/null   # the CPU manager only assigns cores at pod start
k apply -f - <<YAML
apiVersion: apps/v1
kind: Deployment
metadata: { name: victim-postgres }
spec:
  replicas: 1
  selector: { matchLabels: { app: victim-postgres } }
  template:
    metadata: { labels: { app: victim-postgres } }
    spec:
      containers:
        - name: postgres
          image: postgres:17
          env: [{ name: POSTGRES_USER, value: app }, { name: POSTGRES_PASSWORD, value: app }, { name: POSTGRES_DB, value: disputes }]
          resources: { $db }
---
apiVersion: v1
kind: Service
metadata: { name: postgres }
spec: { selector: { app: victim-postgres }, ports: [{ port: 5432 }] }
---
apiVersion: apps/v1
kind: Deployment
metadata: { name: victim-web }
spec:
  replicas: 1
  selector: { matchLabels: { app: victim-web } }
  template:
    metadata: { labels: { app: victim-web } }
    spec:
      containers:
        - name: web
          image: lab14-web:1
          imagePullPolicy: Never
          env: [{ name: DB_URL, value: "jdbc:postgresql://postgres:5432/disputes" }, { name: DB_PASSWORD, value: app }]
          ports: [{ containerPort: 8080, hostPort: 8080 }]
          readinessProbe: { httpGet: { path: /actuator/health, port: 8080 }, periodSeconds: 5 }
          resources: { $web }
YAML
k rollout status deploy/victim-postgres deploy/victim-web --timeout=300s
wait_web
if [ "$aggr" != none ]; then
  k apply -f - <<YAML
apiVersion: v1
kind: Pod
metadata: { name: aggressor }
spec:
  restartPolicy: Never
  containers:
    - name: stress
      image: colinianking/stress-ng:latest
      imagePullPolicy: Never
      args: [${args[$aggr]}, "--timeout", "6m"]
      resources: $aggr_res
YAML
  sleep 15
fi
run_k6 "$exp" "$aggr"
k delete pod aggressor --ignore-not-found >/dev/null
