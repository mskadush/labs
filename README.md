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

## Lab 3: testing SQL race conditions deterministically

No compose services of its own: the tests start their own `postgres:17` (the image already local, never pulled).

What is here:

- `service/src/test/kotlin/labs/lab3/RaceToolkit.kt`: `Connection.pid()`, `Connection.tx()`, `awaitBlocked(observer, pid)`, `MutableClock`, and the suite fixture that starts postgres.
- `RaceUnitTest.kt`: race 1 (break, fix A unique index with the blocked insert then 23505, fix B serializable with 40001), race 2 (lost update, `AND version = 3` fix), race 3 (cleanup vs upload confirmed, both orders), plus `GateHook` pausing `DisputeStore` between check and insert, and `POST /disputes` with an injected clock.
- Service code in `labs.lab3`: `RaceHook` (no-op in production), `DisputeStore` (deliberate check-then-insert), `POST /disputes?transactionId=` (200 opened, 409 already open). Migration `V300__one_open_dispute.sql` creates `one_open_dispute`.
- `load/lab3.js` and `ops/grafana/dashboards/lab3.json`.

Translations from the book: Testcontainers is used directly (`org.testcontainers:testcontainers-postgresql`, as finist-agent does) inside a TestBalloon `testFixture`, not through Spring `@ServiceConnection`; Ryuk is off (`TESTCONTAINERS_RYUK_DISABLED`, its image is not local) and the fixture stops the container. To use the compose postgres instead of a container set `LAB3_JDBC_URL=jdbc:postgresql://localhost:5432/disputes` (plus `LAB3_DB_USER`, `LAB3_DB_PASSWORD`); the tests then truncate its tables and drop `one_open_dispute`. The test thread stays free by running blocking statements in `async(Dispatchers.IO)`. Not built: the optional isolationtester.

Run: `./gradlew :service:test --tests 'labs.lab3.RaceUnitTest*'`.

Load: with the service running and seeded, `sudo docker --config /home/debian/.docker compose exec -T postgres psql -U app disputes -c "DROP INDEX one_open_dispute"`, then `sudo docker --config /home/debian/.docker compose --profile tools run --rm k6 run /scripts/lab3.js`, then the count query from the book. Recreate the index (restart the service re-runs nothing; run the `CREATE UNIQUE INDEX` from `V300`) and run again: lock waits show in the "Locks held by mode" panel.
