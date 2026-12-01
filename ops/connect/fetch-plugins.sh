#!/usr/bin/env bash
# Downloads the Debezium Postgres connector (Maven Central) into the build context. Run once before building connect.
set -euo pipefail
cd "$(dirname "$0")"
V=2.5.4.Final
F=debezium-connector-postgres-$V-plugin.tar.gz
[ -s "$F" ] || curl -fsSL -o "$F" "https://repo1.maven.org/maven2/io/debezium/debezium-connector-postgres/$V/$F"
ls -l "$F"
