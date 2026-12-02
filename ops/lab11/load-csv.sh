#!/usr/bin/env bash
# Usage: ops/lab11/load-csv.sh <pg|mysql|mongo|crdb> <path-to-disputes.csv>   (uncompressed, with header)
# Run with compose in PATH as `dc`, e.g. dc() { sudo docker --config /home/debian/.docker compose "$@"; }
set -euo pipefail
engine=$1; csv=$2
dc() { sudo docker --config /home/debian/.docker compose "$@"; }
case $engine in
  pg)
    dc exec -T pg-bench psql -U app bench -c "\copy disputes FROM STDIN CSV HEADER" < "$csv"
    dc exec -T pg-bench psql -U app bench -c "CREATE UNIQUE INDEX IF NOT EXISTS one_open_dispute ON disputes (consumer_id, transaction_id) WHERE status <> 'CLOSED'" ;;
  mysql)
    dc exec -T mysql-bench mysql --local-infile=1 -uroot -papp bench < ops/lab11/schema-mysql-noindex.sql
    dc cp "$csv" mysql-bench:/tmp/disputes.csv
    dc exec -T mysql-bench mysql --local-infile=1 -uroot -papp bench -e "
      LOAD DATA LOCAL INFILE '/tmp/disputes.csv' INTO TABLE disputes FIELDS TERMINATED BY ',' OPTIONALLY ENCLOSED BY '\"' IGNORE 1 LINES
      (id, transaction_id, consumer_id, merchant_id, status, notes, version, @c, @u)
      SET created_at = STR_TO_DATE(@c, '%Y-%m-%dT%H:%i:%s.%fZ'), updated_at = STR_TO_DATE(@u, '%Y-%m-%dT%H:%i:%s.%fZ');
      ALTER TABLE disputes ADD UNIQUE KEY one_open_dispute (consumer_id, transaction_id, open_flag)" ;;
  mongo)
    dc cp "$csv" mongo-bench:/tmp/disputes.csv
    dc exec -T mongo-bench mongoimport --type csv --headerline --db bench --collection disputes --file /tmp/disputes.csv
    dc exec -T mongo-bench mongosh bench --quiet < ops/lab11/mongo-post-import.js ;;
  crdb)
    dc exec -T crdb-bench mkdir -p /cockroach/cockroach-data/extern
    dc cp "$csv" crdb-bench:/cockroach/cockroach-data/extern/disputes.csv
    dc exec -T crdb-bench ./cockroach sql --insecure -e "
      CREATE TABLE IF NOT EXISTS disputes (id INT8 PRIMARY KEY, transaction_id INT8 NOT NULL, consumer_id INT8 NOT NULL, merchant_id INT8 NOT NULL, status STRING NOT NULL, notes STRING, version INT4 NOT NULL DEFAULT 0, created_at TIMESTAMPTZ NOT NULL, updated_at TIMESTAMPTZ NOT NULL);
      IMPORT INTO disputes (id, transaction_id, consumer_id, merchant_id, status, notes, version, created_at, updated_at) CSV DATA ('nodelocal://1/disputes.csv') WITH skip = '1';
      CREATE UNIQUE INDEX IF NOT EXISTS one_open_dispute ON disputes (consumer_id, transaction_id) WHERE status <> 'CLOSED'" ;;
  *) echo "unknown engine $engine"; exit 2 ;;
esac
