#!/usr/bin/env bash
# Usage: ops/lab11/ycsb.sh <pg|mysql|mongo|crdb> <1|10|30> [workloads, default "a b c e f"]
# Loads <size> GB of YCSB records (1 GB = 1M), runs each workload, writes results/lab11/<engine>-<size>gb.txt.
set -euo pipefail
engine=$1; gb=$2; workloads=${3:-a b c e f}
records=$((gb * 1000000)); ops=$(( records < 5000000 ? records : 5000000 ))
out=results/lab11; mkdir -p "$out"
case $engine in
  pg)    db=postgresql; props="-p pg.host=localhost -p pg.port=5440 -p pg.user=app -p pg.password=app -p pg.db=bench -p pg.sslmode=disable" ;;
  crdb)  db=postgresql; props="-p pg.host=localhost -p pg.port=26257 -p pg.user=root -p pg.password= -p pg.db=defaultdb -p pg.sslmode=disable" ;;
  mysql) db=mysql;      props="-p mysql.host=localhost -p mysql.port=3306 -p mysql.user=app -p mysql.password=app -p mysql.db=bench" ;;
  mongo) db=mongodb;    props="-p mongodb.url=mongodb://localhost:27017/bench" ;;
  *) echo "unknown engine $engine"; exit 2 ;;
esac
y() { sudo docker --config /home/debian/.docker run --rm --network host lab11-go-ycsb "$@"; }
log=$out/$engine-${gb}gb.txt; : > "$log"
{ echo "== load ($records records)"; time y load "$db" -P /go-ycsb/workloads/workloada -p recordcount=$records -p threadcount=32 $props; } 2>&1 | tee -a "$log"
for w in $workloads; do
  echo "== workload $w" | tee -a "$log"
  y run "$db" -P /go-ycsb/workloads/workload$w -p recordcount=$records -p operationcount=$ops -p threadcount=64 $props 2>&1 | tee -a "$log"
done
echo "Per workload read the TOTAL line (OPS) and p95/p99 from $log"
