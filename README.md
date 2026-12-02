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

## Lab 11: Postgres, MySQL, MongoDB and CockroachDB at tens of gigabytes

One engine at a time, each in 4 CPUs and 8 GB with a 2 GB cache (`x-db-limits` at the top of `compose.yaml`). Profiles: `lab11-pg`, `lab11-mysql`, `lab11-mongo`, `lab11-crdb`; each also starts cAdvisor and its own exporter. Data lives under `/workspace/skadush/lab-data/lab11/<engine>` because `/` is too small. Dashboard "Lab 11" is `ops/grafana/dashboards/lab11.json`; scrape jobs `cadvisor`, `postgres-bench`, `mysql-bench`, `mongo-bench`, `crdb-bench` are at the end of `ops/prometheus.yml`.

| Engine | Host port | Notes |
|---|---|---|
| pg-bench | 5440 | user/password app, db bench |
| mysql-bench | 3306 | app/app, db bench |
| mongo-bench | 27017 | no auth |
| crdb-bench | 26257, console 8088 | insecure, user root, db defaultdb |

Image status on this box: `postgres:17` and `mongo:7.0` are the only ones expected; `mysql:8.4`, `cockroachdb/cockroach:v24.2.4` (patch tag to verify), cAdvisor v0.49.1, mysqld-exporter v0.16.0 and `percona/mongodb_exporter:0.42.0` are missing, so only `lab11-pg` can run today. All use `pull_policy: never`.

### Phase B: our schema

`labs.lab11` holds one `DisputeStore` interface with two classes: `JdbcDisputeRepository` (Postgres and CockroachDB over the Postgres driver, MySQL over Connector/J; a `SqlDialect` says how each reports the one-open violation) and `MongoDisputeRepository` (Kotlin coroutine driver, `Document` API). `LAB11_ENGINE=pg|mysql|crdb|mongo` selects the engine; the connection block is in `application.conf` under `lab11`. Passwords come from `LAB11_PASSWORD` (use `app`; CockroachDB ignores it). Routes are the book's: `GET /merchants/{id}/disputes`, `POST /disputes`, `GET /disputes/{id}`, `POST /disputes/{id}/status`. These are written here because Lab 11 branches from Lab 0; they likely overlap Labs 1 and 2 at merge.

Translations: JdbcTemplate becomes plain JDBC on a second Hikari pool named `lab11` (Lab 0 keeps its own Postgres); MongoTemplate becomes the Kotlin coroutine driver; Spring profiles become the config switch. Flyway is replaced by `db/lab11/<postgres|mysql>/V1100__disputes.sql`, run idempotently at startup (Flyway would need a module per engine and must not touch a bulk-loaded table). MongoDB ids come from a counter seeded with the highest imported id: fine for one app instance.

One-open rule: Postgres and CockroachDB partial unique index; MySQL generated `open_flag` in a unique key; MongoDB boolean `open` with a partial unique index.

```
dc() { sudo docker --config /home/debian/.docker compose "$@"; }
dc --profile lab11-pg up -d
psql -v rows=50000000 -h localhost -p 5440 -U app bench -f load/lab11-seed.sql   # bulk load first, index last
LAB11_ENGINE=pg LAB11_PASSWORD=app DB_PASSWORD=app ./gradlew :service:run
dc --profile tools run --rm k6 run -o experimental-prometheus-rw /scripts/lab11.js   # RATE, DURATION, ROWS via -e
```

Other engines: export once with `ops/lab11/export-csv.sql` (psql, writes `/tmp/disputes.csv.gz` on the Postgres server side), gunzip, stop pg, start the other profile, run `ops/lab11/load-csv.sh <mysql|mongo|crdb> disputes.csv`, then start the service with that `LAB11_ENGINE`. For Mongo the service builds its indexes at start, after the import.

### Phase A: go-ycsb

Go is not installed on the host. `ops/lab11/build-ycsb.sh` builds `ops/lab11/go-ycsb/Dockerfile` into the image `lab11-go-ycsb`. Deviation: `golang:1.26` instead of the book's 1.23, because that is the tag the mirror has. The clone needs network access to GitHub and the Go module proxy; check it builds before relying on it. Then:

```
ops/lab11/build-ycsb.sh
ops/lab11/ycsb.sh pg 1        # 1M records; also 10 and 30, and mysql, mongo, crdb
```

It loads, runs workloads A, B, C, E and F, and writes `results/lab11/<engine>-<size>gb.txt`. The load time is printed at the top. Operation count is 5M, or the record count at 1 GB. Check that go-ycsb creates the `usertable` itself for each engine on first load; if not, create it from go-ycsb's docs.

### Smoke

`ops/lab11/smoke-pg.sh` (after `./gradlew :service:installDist`) covers `lab11-pg` only.
