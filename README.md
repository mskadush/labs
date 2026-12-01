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

## Lab 7: sharding with Citus and the hot merchant row

Citus 12.1 (coordinator + 2 workers, a third behind profile `lab7-grow`), all `pull_policy: never`. Host port differs from the book: coordinator is `localhost:15433` (5433 is taken). The service gains package `labs.lab7`, off unless `LAB7_ENABLED=true`. Dashboard: "Lab 7: sharding and the hot row".

Translations: the book's Spring profile `citus` becomes `LAB7_ENABLED` plus a second Hikari pool (`pool="citus"`, lazy start, no Flyway) named in `lab7.citus` of `application.conf`; the password alias is `CITUS_DB_PASSWORD`. Counter mode is a request parameter, not a restart. Wait-event sampling (`lab7_sessions_by_wait`) is a service gauge so Grafana can show the `pg_stat_activity` query. The book's "count from the Lab 5/6 topic" fix is a stand-in `StatsRollup` job that adds new disputes every 5 s; Labs 5 and 6 are not in this branch. `V700__lab7_merchant_stats.sql` also creates `merchants` (0..5000) if absent: a likely merge point with Lab 1.

Citus part:

```
sudo docker compose --profile lab7 up -d
./gradlew :service:installDist
LAB7_ENABLED=true DB_PASSWORD=app CITUS_DB_PASSWORD=app DB_POOL_SIZE=64 service/build/install/service/bin/service &   # Flyway creates the base tables
sudo docker compose exec -T postgres psql -U app disputes < load/seed.sql   # after the service has started; about a minute
ops/citus/setup.sh                      # cluster, schema, copies the seeded base data
sudo docker compose exec -T citus-coord psql -U app disputes < ops/citus/experiments.sql
sudo docker compose --profile tools run --rm k6 run -o experimental-prometheus-rw /scripts/lab7-citus.js
# grow: start w3, then run ops/citus/grow.sql on the coordinator while lab7-citus.js runs
sudo docker compose --profile lab7 --profile lab7-grow up -d
```

Routes `/lab7/consumers/{id}/disputes` (one shard) and `/lab7/merchants/{id}/disputes` (all 32) share the p95 panel.

Hot row part (single Postgres; Flyway makes `merchant_stats` and `merchant_stats_slots` on start; use `DB_POOL_SIZE=64`):

```
curl -XPOST localhost:8080/lab7/stats/reset
sudo docker compose --profile tools run --rm k6 run -e MODE=none   -o experimental-prometheus-rw /scripts/lab7-hot.js   # baseline
sudo docker compose --profile tools run --rm k6 run -e MODE=single -o experimental-prometheus-rw /scripts/lab7-hot.js   # break
sudo docker compose --profile tools run --rm k6 run -e MODE=slots  -o experimental-prometheus-rw /scripts/lab7-hot.js   # fix 1
curl -XPOST localhost:8080/lab7/rollup/start; ... -e MODE=async ...                                                     # fix 2
curl localhost:8080/lab7/merchants/1/stats?mode=slots
```
