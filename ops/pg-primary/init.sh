#!/bin/bash
set -e
psql -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB" \
  -c "CREATE ROLE repl WITH REPLICATION LOGIN PASSWORD 'repl';" \
  -c "CREATE TABLE acks (n bigint PRIMARY KEY);"
echo "host replication repl all scram-sha-256" >> "$PGDATA/pg_hba.conf"
