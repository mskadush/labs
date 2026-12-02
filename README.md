# Scaling labs

One Kotlin service (Ktor, runs on the host), one `compose.yaml` with per-lab profiles, one `ops/` folder.

## Lab 0: shared base

Postgres, postgres-exporter, Prometheus, Grafana and k6, plus the service on the host.

Host ports differ from the book because this box has 3000 and 9090 taken:

| What | URL |
|---|---|
| Prometheus | http://localhost:19090 |
| Grafana (dashboard "Scaling labs: base") | http://localhost:13000 |
| Service | http://localhost:8080 (`/ping`, `/actuator/prometheus`) |
| Postgres | localhost:5432 (app/app, db disputes) |

On this box root has no compose plugin, so `sudo docker compose` only prints help; every compose command here uses `sudo docker --config /home/debian/.docker compose`.

All compose images use `pull_policy: never` (the pinned tags are already local). Gradle runs on JDK 21 (set in `gradle.properties`).

Stack: Ktor on Netty, not the book's Spring Boot, following finist-agent (`/workspace/skadush/git/finist-agent/develop`, see `CONVENTIONS.md`). Translations from the book:

| Book (Spring) | Here (Ktor) |
|---|---|
| Actuator + Micrometer, `/actuator/prometheus` | `ktor-server-metrics-micrometer` + Prometheus registry, `/metrics` |
| `http_server_requests_seconds_*`, tag `uri` | `ktor_http_server_requests_seconds_*`, tag `route` (dashboard PromQL changed to match) |
| JdbcTemplate + Hikari | Plain JDBC on a Hikari pool, run on the IO dispatcher; `hikaricp_*` names unchanged |
| Flyway starter | Flyway called at startup (`V1__init.sql` unchanged) |
| `application.yml`, password `app` in the file | `application.conf`; the password is a secret, so it comes only from `DB_PASSWORD` |

Deviations from finist-agent: it pushes metrics over OTLP, here Prometheus scrapes (the book's model); its Mongo and `framework` library (not on Central) are replaced by Postgres and plain Ktor routing; Gradle 9.2.1 and Kotlin 2.3.0 as there, but the toolchain is JDK 21 (host pin) instead of 25.

Run:

```
sudo docker --config /home/debian/.docker compose up -d
DB_PASSWORD=app ./gradlew :service:run     # Flyway creates the schema on start
sudo docker --config /home/debian/.docker compose exec -T postgres psql -U app disputes < load/seed.sql   # about a minute
sudo docker --config /home/debian/.docker compose --profile tools run --rm k6 run -o experimental-prometheus-rw /scripts/ping.js
```

Lint: `./gradlew :service:detekt :service:detektMain`. Test: `./gradlew :service:test`. Done when Prometheus Targets (`/targets`) show `app` and `postgres` UP and the Grafana panels move during the k6 run.

## Lab 5: CDC from Postgres through Debezium and Kafka into Elasticsearch

Profile `lab5`: kafka (9092), kafka-exporter, connect (REST on 18083), elasticsearch (9200). Prometheus gets a `kafka` job; the dashboard is "Lab 5: CDC to Elasticsearch" (http://localhost:13000). Postgres already runs with `wal_level=logical` (Lab 0).

### What differs from the book on this box

- **Debezium** comes from Maven Central, not Confluent Hub: `ops/connect/fetch-plugins.sh` downloads the 2.5.4.Final plugin tarball into the build context (git-ignored), and `ops/connect/Dockerfile` unpacks it into the plugin path.
- **Elasticsearch sink: the book's fallback.** The Confluent sink 14.1.1 is only on Confluent Hub, so `EsSink` (package `labs.lab5`) is a plain Kafka consumer in the Ktor service that bulk-indexes through ES's REST API with the Ktor client. Group `connect-es-disputes` (so the lag PromQL is unchanged), record key `{"id":42}` becomes document id `42` (replays overwrite), a tombstone deletes, offsets commit only after ES accepted the batch, a failed batch is rewound and retried. It runs only with `LAB5_ENABLED=true`.
- `ops/connect/es-disputes.json` and the commented lines in the Dockerfile are the ready real-sink variant: put `confluentinc-kafka-connect-elasticsearch-14.1.1.zip` in `ops/connect/`, uncomment, rebuild, register the JSON, and leave `LAB5_ENABLED` unset.
- Spring to Ktor: `RestClient` to Ktor client, spring-kafka to the plain `kafka-clients` consumer, `@Transactional` to a JDBC transaction in `DisputeStore`.
- `POST /disputes/{id}/status` (bumps version, writes a `dispute_events` row) is written here because Lab 0 lacks it; Lab 2 defines the same route, so drop this one at merge.
- The freshness probe polls `_doc/{id}?realtime=false` for `_source.version >= the updated version`, on one update in five. A plain GET is realtime and would hide the refresh interval the book says adds about a second; the version check is exact where the status can repeat.

### Run

```
ops/connect/fetch-plugins.sh
sudo docker --config /home/debian/.docker compose --profile lab5 up -d --build
curl -s localhost:18083/connector-plugins | grep -o PostgresConnector
./gradlew :service:installDist
DB_PASSWORD=app LAB5_ENABLED=true service/build/install/service/bin/service &   # Flyway creates the tables on start
sudo docker --config /home/debian/.docker compose exec -T postgres psql -U app disputes < load/seed.sql   # once the service is up
curl -s -X PUT -H 'Content-Type: application/json' localhost:18083/connectors/pg-disputes/config -d @ops/connect/pg-disputes.json
curl -s 'localhost:8080/disputes/search-es?q=note'
sudo docker --config /home/debian/.docker compose --profile tools run --rm k6 run -o experimental-prometheus-rw /scripts/lab5.js
```

### Experiments mapped to the stand-in sink

| Book | Here |
|---|---|
| Initial snapshot | Register `pg-disputes`; watch the lag panel spike and drain as `EsSink` indexes. |
| Steady state | Run `lab5.js`; read the freshness p95 panel. |
| `PUT /connectors/es-disputes/pause` and `/resume` | `curl -X PUT localhost:8080/lab5/sink/pause` and `.../resume` (`GET /lab5/sink` shows the state). Lag and freshness climb while the app stays healthy. Add the Grafana alert on the lag panel (above 1000 for 1m) in the UI. |
| Replay is safe | Restart the service, compare `curl localhost:9200/lab.public.disputes/_count` with `SELECT count(*) FROM disputes;`. |
| `docker --config /home/debian/.docker compose stop connect` | Same: run the update load, then the `pg_replication_slots` query from the book; the slot grows until Connect returns. |

Done when you can stall the sink, see lag in Grafana before the app shows anything, and explain why `/disputes/search-es` never shows a wrong status (ES gives ids, Postgres gives the live row).

Tests: `./gradlew :service:test` (`EsSinkUnitTest`: id mapping, bulk body, pause then resume against a mock consumer and a mock ES).

## Lab 12c-12f: ClickHouse, Neo4j, ScyllaDB and pgvector

Each sub-lab has its own compose profile (`lab12c`, `lab12d`, `lab12e`, `lab12f`) and runs alone. The service code is package `labs.lab12`, wired by one line in `Application.kt`; every store client connects on first use, so the service starts with none of them up. Migration `V1200__lab12_follows.sql` adds `follows` and `celebrities`. Dashboard: "Lab 12c-12f" (http://localhost:13000); k6 script `load/lab12.js`. Big data lives under `/workspace/skadush/lab-data/lab12/`.

### What differs from the book on this box

- **Images:** `clickhouse/clickhouse-server:24.8`, `neo4j:5.24`, `scylladb/scylla:6.2` and `pgvector/pgvector:pg17` are not on the box yet; compose pins them with `pull_policy: never`.
- **Ports:** ClickHouse HTTP on 18123, pgvector on 15435 (5433 and 5434 are taken). Neo4j 7474/7687 and Scylla 9042 as in the book.
- **ClickHouse login:** the image disables the `default` user unless one is set, so compose sets `CLICKHOUSE_USER=lab` and `CLICKHOUSE_PASSWORD=lab` (also in `application.conf`; a local throwaway). A ClickHouse error answers 502.
- **12e timing:** the first post after a cold start takes seconds (session open, schema creation). Post once as a warm-up before timing fan-out.
- **12c** needs Lab 5's pipeline: profile `lab12c` adds `lab12c` to kafka, kafka-exporter and connect. ClickHouse reads the Debezium topic `lab.public.disputes`, whose values are unwrapped rows, so the Kafka table skips unknown fields.
- **12e** is the book's `scylla` block under profile `lab12e` (the book's single `lab12` profile is split). The driver is DataStax 4.17.0 from Maven Central, used through `executeAsync(...).await()`. Schema is created on first use, plus `feed.author_posts` for the hybrid.
- **12f** runs a second Postgres (`pgvector`, database `vectors`) because `postgres:17` has no extension. Its DDL is the container init script, not Flyway.
- Neo4j password is `labs-neo4j` unless `NEO4J_PASSWORD` is set (a local throwaway, so it sits in `application.conf`).

### Run each sub-lab

Start the service once (Flyway creates `follows` and `celebrities`):

```
./gradlew :service:installDist
DB_PASSWORD=app service/build/install/service/bin/service &
```

**12c.** `ops/connect/fetch-plugins.sh`, then `docker compose --profile lab12c up -d --build`, seed with `load/seed.sql` (see Lab 5), register `ops/connect/pg-disputes.json` as in Lab 5. Then:

```
curl 'localhost:8080/lab12/c/counts'                       # postgres vs clickhouse rows; wait until equal
curl 'localhost:8080/lab12/c/monthly?store=pg'
curl 'localhost:8080/lab12/c/monthly?store=ch'             # FINAL
curl 'localhost:8080/lab12/c/monthly?store=ch&final=false' # shows what FINAL costs
curl 'localhost:8080/lab12/c/sizes'                        # pg_total_relation_size vs system.parts
```

Update disputes with Lab 5's `POST /disputes/{id}/status` and compare `final=false` against `FINAL` counts: updates arrive as new rows until a merge collapses them.

**12d.** `ops/lab12/seed-follows.sh` (Postgres has to be up; writes `users.csv` and `follows.csv` under `lab-data/lab12/neo4j-import/`; `USERS=20000 EDGES=250000` for a small run), then `docker compose --profile lab12d up -d neo4j` and `ops/lab12/neo4j-load.sh` (LOAD CSV, slow at 20M edges). Skew: account 1 has about a million followers.

```
curl localhost:8080/lab12/d/hop1/5000                                  # index, fast
curl 'localhost:8080/lab12/d/reach/5000?store=pg&hops=3&timeout=60'    # recursive CTE
curl 'localhost:8080/lab12/d/reach/5000?store=neo4j&hops=3&timeout=60'
```

Raise hops from 1 to 3 on both stores; `timedOut: true` means the query hit `timeout`. `LAB=d STORE=pg k6 run load/lab12.js` drives it.

**12e.** `ops/lab12/seed-follows.sh` first (12e reads followers from Postgres), then `docker compose --profile lab12e up -d scylla`.

```
curl -X POST 'localhost:8080/lab12/e/celebrities/refresh?threshold=100000'
curl -X POST 'localhost:8080/lab12/e/post/42?mode=fanout'          # an ordinary author
curl 'localhost:8080/lab12/e/feed/7?mode=fanout'
curl -X POST 'localhost:8080/lab12/e/post/1?mode=fanout&maxRows=2000000'   # break it: watch rows/s and duration
curl -X POST 'localhost:8080/lab12/e/post/1?mode=hybrid'           # one write, no fan-out
curl 'localhost:8080/lab12/e/feed/7?mode=hybrid'                   # celebrity posts merged at read time
```

Panels: timeline rows written per second, and the fan-out duration (the wait of the last follower). Fan-out of account 1 is millions of writes; `maxRows` caps a trial.

**12f.** `docker compose --profile lab12f up -d pgvector`, `ops/lab12/seed-vectors.sh` (`POSTS=20000` for a small run; 1M x 384 takes a while), then:

```
curl -X POST 'localhost:8080/lab12/f/index?mode=hnsw'            # buildMillis; also ivfflat, exact (drops both)
curl 'localhost:8080/lab12/f/recall?mode=hnsw&ef=40&queries=20'  # recall, avgExactMillis, avgModeMillis
curl 'localhost:8080/lab12/f/recall?mode=hnsw&ef=200&queries=20'
curl -X POST 'localhost:8080/lab12/f/index?mode=ivfflat'
curl 'localhost:8080/lab12/f/recall?mode=ivfflat&probes=10'
```

Pass `posts=<n>` to recall when you seeded fewer than 1M. Exact mode turns index scans off for the transaction, so it is the reference both for recall and for latency.

Tests: `./gradlew :service:test` (`Lab12UnitTest`: recall, feed merge, ClickHouse client against a mock engine, query timing).
