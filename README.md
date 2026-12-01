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

## Lab 8: sync vs async replication cost with injected latency

Mostly pgbench and psql; no Kotlin code is involved (the Ktor service is not used in this lab). Grafana is optional.

Host differences from the book:

| Book | Here |
|---|---|
| `pg-primary` on host port 5434 | 15434 (5434 is taken on this box) |
| `docker compose ...` | `$DC`, default `sudo docker compose --profile lab8` (set `DC="sudo docker --config /home/debian/.docker compose --profile lab8"` if the default cannot find credentials), `pull_policy: never` on every image |
| none | extra `pg-primary-exporter` (postgres-exporter v0.16.0 with `ops/pg-primary/queries.yaml`) and Prometheus job `pg_primary`, so `ops/grafana/dashboards/lab8.json` can plot tps and replication lag |

`ops/lab8/lab8.sh` wraps the book's commands (override the compose command with `DC=...`). Run from the repo root:

```
ops/lab8/lab8.sh up                  # primary + toxiproxy + proxy + standby; prints pg_stat_replication
ops/lab8/lab8.sh init                # pgbench -i -s 10
ops/lab8/lab8.sh bench               # 1. async, no latency: record average latency and tps
ops/lab8/lab8.sh latency on          # 12 ms each way = 25 ms round trip (use 'latency on 25' for more)
ops/lab8/lab8.sh bench               # 2. async + latency; then 'lag' shows write/flush/replay lag
ops/lab8/lab8.sh sync on             # 3. sync + latency
ops/lab8/lab8.sh bench
ops/lab8/lab8.sh bench "-c synchronous_commit=local"   # 4. per-transaction choice
# 5. start 'bench' in one shell; in another: $DC stop pg-standby
#    commits hang; '$DC start pg-standby' releases them
# 6. loss window (async+latency first, then repeat after 'sync on'):
ops/lab8/lab8.sh loss                # in one shell
$DC kill pg-primary     # in another, mid-run
ops/lab8/lab8.sh promote             # last acked vs max(n) on the standby = the RPO
ops/lab8/lab8.sh down                # down -v; rebuild between runs
```

The loss loop inserts through `docker compose exec` (unix socket) instead of host psql, so no host client is needed. Grafana (13000) dashboard "Scaling labs: Lab 8 replication" needs `$DC up -d prometheus grafana`.
Done when: you have a latency/tps table for steps 1 to 4, saw step 5 hang, and measured the step 6 gap in both modes.
