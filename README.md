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

## Lab 12a/12b: logs in Loki, traces in Tempo

Profile `lab12` adds Loki and Tempo. Grafana gets Loki and Tempo data sources next to Prometheus (`ops/grafana/datasources/lab12.yml`).

| Book (Spring) | Here (Ktor) |
|---|---|
| `logback-spring.xml` + loki4j appender | `logback.xml` + `com.github.loki4j:loki-logback-appender:1.5.2`, labels `app=service,instance=${PORT:-8080}`, `JsonLayout` message |
| `management.tracing.sampling.probability: 1.0` | OTel SDK with `Sampler.alwaysOn()` in `labs.lab12.Telemetry` |
| `management.otlp.tracing.endpoint` | `otel.endpoint` in `application.conf`, OTLP/HTTP to Tempo |
| Boot tracing of requests | `opentelemetry-ktor-3.0` server plugin (`KtorServerTelemetry`) |
| JDBC spans | `opentelemetry-jdbc` wraps the Hikari data source (`Database.connect(..., wrap)`) |
| trace ID in the log pattern | `opentelemetry-logback-mdc-1.0` puts `trace_id` in the MDC; it is in the console pattern, and in the Loki JSON as `mdc_trace_id` |
| Grafana links logs to traces | Loki `derivedFields` (trace_id to Tempo) and Tempo `tracesToLogsV2` (back to Loki) |

OTel 1.65.0 and instrumentation 2.31.0-alpha are finist-agent's pins. Images are the mirror tags, not the book's: Loki 3.3.2 (book 3.2.1) and Tempo 2.7.1 (book 2.6.1), `pull_policy: never`. They may not be pulled to this box yet.

Ports remapped (taken on this box): Loki 13100, Tempo query 13200, Tempo OTLP/HTTP 14318.

Endpoints added in `labs.lab12`: `GET /lab12/disputes?merchant_id=N` (the unindexed count of Lab 1 step 1) and `GET /lab12/duplicate?dispute_id=N` (409, logs `DuplicateKey` at ERROR from the StatusPages mapping). The service logs at WARN and ERROR only, so the normal line is a WARN.

Run:

```
sudo docker --config /home/debian/.docker compose --profile lab12 up -d
DB_PASSWORD=app ./gradlew :service:run
curl localhost:8080/lab12/disputes?merchant_id=7; curl -i localhost:8080/lab12/duplicate?dispute_id=42
```

- Grafana (13000), Explore, Loki: `{app="service"} | json | level="ERROR"`, then `sum by (instance) (count_over_time({app="service"} |= "DuplicateKey" [1m]))` under load.
- Break it: add `dispute_id` to the label pattern in `logback.xml`; watch `loki_ingester_memory_streams` (Loki `/metrics`) grow. Ids belong in the line.
- Traces: seed with `load/seed.sql`, drop the Lab 1 index if present, call `/lab12/disputes`, open the trace in Tempo: the JDBC span is nearly the whole request. Click the log line's `mdc_trace_id` to jump to it; in LogQL use `{app="service"} | json | mdc_trace_id!=""`.
- Tempo's untagged search (`/api/search?limit=5`) needs about 20 s after a request before it returns traces.
