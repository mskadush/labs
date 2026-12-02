#!/usr/bin/env bash
# Run inside a VM (limactl shell <vm> -- ops/lab14/scripts/exp.sh <tool> <action> [arg]).
# One verb set for all three engines, so experiments 1 to 5 read the same:
#   deploy              exp 1: time from command to everything healthy, plus lines of config
#   where               which node each web replica runs on (exp 4)
#   kill                exp 2: kill one web replica's container now, print the timestamp
#   scale N             exp 3: scale web to N, print how long until N replicas are ready
#   bad-rollout         exp 5: roll out lab14-web:bad (health returns 500), watch what the engine does
#   undo                k3s only: kubectl rollout undo (Swarm and Nomad roll back on their own)
#   status | clean
set -euo pipefail
tool=${1:?swarm|nomad|k3s}; act=${2:?action}; arg=${3:-}
root=$(cd "$(dirname "$0")/.." && pwd)
now() { date +%s.%N; }
elapsed() { awk -v a="$1" -v b="$(now)" 'BEGIN{printf "%.1f s\n", b-a}'; }
k() { sudo k3s kubectl "$@"; }
export NOMAD_ADDR=${NOMAD_ADDR:-http://$(. "$(dirname "$0")/common.sh"; node_ip):4646}

ready_count() {   # healthy web replicas right now
  case $tool in
    swarm) sudo docker service ls --filter name=lab_web --format '{{.Replicas}}' | cut -d/ -f1 ;;
    nomad) nomad job allocs -json lab | jq '[.[]|select(.TaskGroup=="web" and .ClientStatus=="running" and (.DeploymentStatus.Healthy // false))]|length' ;;
    k3s)   k get deploy web -o jsonpath='{.status.readyReplicas}' | sed 's/^$/0/' ;;
  esac
}
wait_ready() { until [ "$(ready_count)" -ge "$1" ] 2>/dev/null; do sleep 0.5; done; }

case $act in
  deploy)
    t0=$(now)
    case $tool in
      swarm)
        sudo docker node update --label-add role=data "$(hostname)" >/dev/null
        sudo docker stack deploy --resolve-image never -c "$root/swarm/stack.yaml" lab
        wait_ready 3
        until [ "$(sudo docker service ls --filter name=lab_postgres --format '{{.Replicas}}')" = 1/1 ]; do sleep 0.5; done
        files="$root/swarm/stack.yaml $root/swarm/prometheus.yml" ;;
      nomad)
        for j in lb obs cadvisor; do nomad job run -detach "$root/nomad/$j.nomad.hcl" >/dev/null; done   # support jobs, not timed
        t0=$(now)
        nomad job run "$root/nomad/lab.nomad.hcl"        # blocks until the deployment is healthy
        files="$root/nomad/lab.nomad.hcl $root/nomad/lb.nomad.hcl $root/nomad/obs.nomad.hcl $root/nomad/cadvisor.nomad.hcl" ;;
      k3s)
        k apply -f "$root/k8s/"
        k rollout status deploy/postgres deploy/redis deploy/web --timeout=300s
        files="$root/k8s/*.yaml" ;;
    esac
    echo "deploy: all healthy after $(elapsed "$t0")"
    echo "lines of config (incl. Prometheus/LB/cAdvisor): $(cat $files | wc -l)" ;;
  where)
    case $tool in
      swarm) sudo docker service ps lab_web --filter desired-state=running --format '{{.Node}}' | sort | uniq -c ;;
      nomad) nomad job allocs -json lab | jq -r '.[]|select(.TaskGroup=="web" and .ClientStatus=="running")|.NodeName' | sort | uniq -c ;;
      k3s)   k get pods -l app=web -o wide ;;
    esac ;;
  kill)
    case $tool in
      swarm) cid=$(sudo docker ps -q --filter name=lab_web | head -1); echo "kill at $(date +%T.%N) ($cid)"; sudo docker kill "$cid" ;;
      nomad) cid=$(sudo docker ps -q --filter name=web- | head -1); echo "kill at $(date +%T.%N) ($cid)"; sudo docker kill "$cid" ;;
      k3s)   cid=$(sudo k3s crictl ps --name web -q | head -1); echo "kill at $(date +%T.%N) ($cid)"; sudo k3s crictl stop --timeout 0 "$cid" ;;
    esac ;;
  scale)
    n=${arg:?replica count}; t0=$(now)
    case $tool in
      swarm) sudo docker service scale "lab_web=$n" >/dev/null ;;
      nomad) nomad job scale lab web "$n" >/dev/null ;;
      k3s)   k scale deploy/web --replicas="$n" >/dev/null ;;
    esac
    wait_ready "$n"; echo "scale to $n: $n replicas ready after $(elapsed "$t0") (traffic: see the requests-per-replica panel)" ;;
  bad-rollout)
    t0=$(now)
    case $tool in
      swarm) sudo docker service update --detach --image lab14-web:bad lab_web >/dev/null
             for _ in $(seq 1 90); do sudo docker service inspect lab_web --format '{{.UpdateStatus.State}} {{.Spec.TaskTemplate.ContainerSpec.Image}}'; sleep 2; done ;;
      nomad) nomad job run -detach -var web_image=lab14-web:bad "$root/nomad/lab.nomad.hcl" >/dev/null
             for _ in $(seq 1 60); do nomad deployment list -json | jq -r '.[0]|"\(.Status) \(.StatusDescription)"'; sleep 3; done ;;
      k3s)   k set image deploy/web web=lab14-web:bad
             k rollout status deploy/web --timeout=120s || echo "rollout stalled as expected; old pods still serving:"
             k get pods -l app=web; echo "fix: ops/lab14/scripts/exp.sh k3s undo" ;;
    esac
    echo "observed for $(elapsed "$t0")" ;;
  undo) [ "$tool" = k3s ] && k rollout undo deploy/web && k rollout status deploy/web ;;
  status)
    case $tool in
      swarm) sudo docker stack ps lab --no-trunc | head -30 ;;
      nomad) nomad job status lab ;;
      k3s)   k get pods,svc,hpa -o wide ;;
    esac ;;
  clean)
    case $tool in
      swarm) sudo docker stack rm lab ;;
      nomad) for j in lab lb obs cadvisor; do nomad job stop -purge "$j" || true; done ;;
      k3s)   k delete -f "$root/k8s/" --ignore-not-found ;;
    esac ;;
  *) echo "unknown action $act" >&2; exit 2 ;;
esac
