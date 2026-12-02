#!/usr/bin/env bash
# Lab 13 last mile: Pumba netem on every k6 client container (scaling-labs-k6-cpt/lag/sao, also `run` containers).
#   pumba.sh delay            15 ms +- 5 ms (default, experiments 1-5)
#   pumba.sh jitter           15 ms +- 50 ms (experiment 6)
#   pumba.sh loss             2 % packet loss, a second Pumba beside the delay one (experiment 6)
#   pumba.sh stop             remove all Pumba containers
set -euo pipefail
DK="sudo docker --config /home/debian/.docker"
IMG=gaiaadm/pumba:0.10.1
TC=gaiadocker/iproute2
RE="re2:^scaling-labs-k6-"
run() { # name netem-args...
  name=$1; shift
  $DK rm -f "$name" >/dev/null 2>&1 || true
  $DK run -d --pull never --name "$name" -v /var/run/docker.sock:/var/run/docker.sock "$IMG" \
    netem --duration 2h --tc-image "$TC" "$@" "$RE"
}
case "${1:-delay}" in
  delay)  run pumba-lastmile delay --time 15 --jitter 5 --distribution normal ;;
  jitter) run pumba-lastmile delay --time 15 --jitter 50 --distribution normal ;;
  loss)   run pumba-loss loss --percent 2 ;;
  stop)   $DK rm -f pumba-lastmile pumba-loss ;;
  *) echo "usage: $0 delay|jitter|loss|stop" >&2; exit 2 ;;
esac
