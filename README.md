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

## Lab 6: intake queue, 202 Accepted and idempotency keys

Run with profiles `lab2` (Redis) and `lab6` (Kafka, Kafka exporter; `lab6` also lists Redis and its exporter). Dashboard "Lab 6: intake queue" at Grafana 13000.

Translations from the book: spring-kafka -> the plain `kafka-clients` (3 consumer coroutines in one group, `enable.auto.commit=false`, manual `commitSync`); `KafkaTemplate.send().get()` -> a suspending send that resumes on broker ack (`acks=all`, idempotent producer); `StringRedisTemplate` -> Lettuce; `@KafkaListener` -> `IntakeWorkers`; `Counter("intake_outcomes")` unchanged (`intake_outcomes_total`). Migration is `V600__intake.sql` (the book's `V2__intake.sql`); it also creates `one_open_dispute` if Lab 1 has not (`IF NOT EXISTS`). Endpoints: `POST /disputes/sync` (201 or 409), `POST /disputes` (header `Idempotency-Key`, 202 `{ref}`), `GET /intake/{ref}` (PENDING, OPENED with disputeId, REJECTED with reason), and a helper `GET /lab6/sample?n=` for the load script. Both write paths insert the dispute and a `dispute_events` row in one transaction. Knobs (env): `INTAKE_WORKERS` (0 = API-only instance), `INTAKE_COMMIT_EVERY` (default 1, the book's ack-mode record; raise it to widen the redelivery window), `INTAKE_IDEMPOTENT_INSERT=false` (drops `ON CONFLICT (intake_ref)`).

Run:

```
sudo docker --config /home/debian/.docker compose --profile lab6 up -d          # kafka, kafka-exporter, redis, redis-exporter
sudo docker --config /home/debian/.docker compose exec kafka /opt/kafka/bin/kafka-topics.sh --bootstrap-server localhost:9092 --create --if-not-exists --topic dispute-intake --partitions 6
DB_PASSWORD=app ./gradlew :service:run
# once, after seeding transactions (see Lab 0): the sample the k6 scripts read
sudo docker --config /home/debian/.docker compose exec -T postgres psql -U app disputes -At -F, -c "SELECT consumer_id, id FROM transactions TABLESAMPLE BERNOULLI (10) LIMIT 100000" > load/lab6-transactions.csv
sudo docker --config /home/debian/.docker compose --profile tools run --rm -e ENDPOINT=/disputes/sync k6 run -o experimental-prometheus-rw /scripts/lab6.js   # sync spike
sudo docker --config /home/debian/.docker compose --profile tools run --rm k6 run -o experimental-prometheus-rw /scripts/lab6.js                              # queued spike
sudo docker --config /home/debian/.docker compose --profile tools run --rm k6 run /scripts/lab6-doubletap.js    # double tap + genuine duplicate
```

Redelivery: run a second instance with `./gradlew :service:run --args="-port=8081"` and `INTAKE_COMMIT_EVERY=500`, `kill -9` it mid-run, restart it, then run the duplicates query from the book. For the second half drop the constraint (`ALTER TABLE disputes DROP CONSTRAINT disputes_intake_ref_key`) and restart with `INTAKE_IDEMPOTENT_INSERT=false`.
