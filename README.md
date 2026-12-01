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

## Lab 4: full-text and fuzzy search in Postgres

No new compose services: Lab 0's Postgres, Prometheus, Grafana and k6 are enough. Dashboard "Lab 4: search"
(`ops/grafana/dashboards/lab4.json`) at http://localhost:13000: p95 for `/disputes/search`, the status update and
`/merchants/search`, and total vs HOT updates on `disputes` (from postgres-exporter's `pg_stat_user_tables_*`).

Translations: `JdbcTemplate` becomes plain JDBC on the Hikari pool (`labs.lab4.PostgresSearchStore`); the routes are
`labs.lab4.SearchRoutes`, wired by one line in `Application.kt`. JSON is encoded with kotlinx.serialization (no
ContentNegotiation, to keep the shared app setup untouched). New dependency: `kotlinx-serialization-json` and the
serialization compiler plugin, a likely merge point with other labs.

Deviations from the book:
- Lab 2's status-update route is not in the base, so Lab 4 carries a minimal one, `POST /lab4/disputes/{id}/status?to=X`
  (same UPDATE: status, updated_at, version). Likely merge point with Lab 2.
- Migration `V400__lab4_merchants.sql` creates `pg_trgm` and the `merchants` table only. The `search` column and the
  GIN indexes are created by hand (the experiment), and the index size is read with psql, not charted.
- `/disputes/search?mode=ilike` is the naive experiment; the default `fts` needs the `search` column.
- `/merchants/search?threshold=0.2` sets `pg_trgm.similarity_threshold` for that request only.

Run, after the Lab 0 steps (compose up, service, `load/seed.sql`). `P` is `sudo docker --config /home/debian/.docker compose exec -T postgres psql -U app disputes`:

```
$P < load/lab4/01-seed-text.sql          # random words in notes, 5000 merchants
# 1. naive: Seq Scan, p95 in the hundreds of ms
sudo docker --config /home/debian/.docker compose --profile tools run --rm -e MODE=ilike k6 run -o experimental-prometheus-rw /scripts/lab4-search.js
# 2. write cost, BEFORE the index
$P < load/lab4/hot.sql
sudo docker --config /home/debian/.docker compose --profile tools run --rm k6 run -o experimental-prometheus-rw /scripts/lab4-update.js
$P < load/lab4/hot.sql
# 3. full text with GIN (column `search`, index d_search), then repeat the search and update runs
$P < load/lab4/02-fts.sql
sudo docker --config /home/debian/.docker compose --profile tools run --rm k6 run -o experimental-prometheus-rw /scripts/lab4-search.js
sudo docker --config /home/debian/.docker compose --profile tools run --rm k6 run -o experimental-prometheus-rw /scripts/lab4-update.js
$P < load/lab4/hot.sql                    # HOT share drops, update p95 rises
# 4. typos
$P < load/lab4/03-trgm.sql
curl 'localhost:8080/merchants/search?q=skyln%20air'; curl 'localhost:8080/merchants/search?q=ocaen%20fods&threshold=0.2'
# stemming: SELECT to_tsvector('english', 'cancelled flights were delayed');
$P < load/lab4/04-drop-fts.sql            # back to "before"
```

Index size: `SELECT pg_size_pretty(pg_relation_size('d_search'));`. `load/lab4/smoke.sh` runs the whole path on 20k rows.
