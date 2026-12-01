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

## Lab 1: index order and the one-open-dispute rule

Needs the base stack and the seed (Lab 0); no extra compose service, so there is no `lab1` profile. Flyway `V100__lab1_pg_stat_statements.sql` creates the `pg_stat_statements` extension (the book's "once, in psql"); `postgres` already preloads it. Grafana dashboard "Lab 1: index order" (http://localhost:13000) is provisioned from `ops/grafana/dashboards/lab1.json`.

Ktor translations: `GET /merchants/{merchantId}/disputes?status=&from=&to=` is plain JDBC (`labs.lab1.DisputeRepository`, the book's SQL unchanged, text lines out). Spring's `DuplicateKeyException` becomes a `SQLException` with SQLSTATE `23505`, answered as HTTP 409 by `POST /disputes?transactionId=&consumerId=&merchantId=` and `POST /disputes/{id}/status?status=`. The route tag is `route`, so the dispute panel filters `route="/merchants/{merchantId}/disputes"`.

Run (psql helper: `P="sudo docker compose exec -T postgres psql -U app disputes"`):

```
sudo docker compose up -d
DB_PASSWORD=app ./gradlew :service:run
sudo docker compose exec -T postgres psql -U app disputes < load/seed.sql
sudo docker compose --profile tools run --rm k6 run -o experimental-prometheus-rw /scripts/lab1.js   # 3 min ramp
```

Experiments, in order, with the scripts in `ops/lab1/` (each under load; run `explain.sql` with `-v m=<real merchant id>` between steps; reset stats with `00-reset.sql`):

1. No index: `explain.sql` shows a Seq Scan.
2. `01-wrong-order.sql` (d_wrong), then `explain.sql`.
3. `02-right-order.sql` (drops d_wrong, creates d_msd), then `explain.sql`.
4. `explain-prefix.sql` with only d_msd: the index is ignored.
5. `03-partial.sql` (d_open) and compare sizes.
6. `statements.sql` for the pg_stat_statements comparison.
7. `one-open-dispute.sql`: the unique partial index and the 23505 / 409 steps.

`CREATE INDEX CONCURRENTLY` cannot run inside a transaction: pipe each file with `psql -f`, one statement per call is not needed, but do not wrap files in `BEGIN`.
