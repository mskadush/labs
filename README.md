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

## Lab 9: SSE and the connection registry

Profile `lab9` starts its own Redis (`redis-lab9`, host port 16379) and a Redis exporter. The service is one app in three roles, chosen at start with `-P:lab9.role=...`: `core` (publishes status changes), `gateway` (holds SSE streams), `off` (default, Labs 0-8). Dashboard: "Lab 9" in Grafana (http://localhost:13000).

Translations from the book (Spring) to Ktor:

| Book | Here |
|---|---|
| `SseEmitter(0L)` | `ktor-server-sse` `sse("/stream")`; no server-side timeout; 10 s `heartbeat` comment |
| `RedisMessageListenerContainer`, data-redis | Lettuce (`lettuce-core`) pub/sub, streams and keys directly |
| Spring profile `gateway`, `--gateway.id` | `-P:lab9.role=gateway -P:lab9.gatewayId=gw1 -P:ktor.deployment.port=8091` |
| `tomcat.max-connections`, `async.request-timeout` | Not needed: Netty has no connection cap and SSE has no timeout. Raise `ulimit -n` (5000 streams need more than 1024 fds) |
| Micrometer `Gauge`/`Counter`/`Timer` | Same meters on the Prometheus registry; names unchanged |

Other deviations: the Prometheus targets for 8091/8092 are two appended jobs (`lab9-gateways`, `lab9-redis`) instead of extra targets on the `app` job, so shared lines stay untouched. The Lab 2 k6 script is not on this branch, so `POST /lab9/status` on the core and `load/lab9.js` stand in for it. The load client opens one blocking read per virtual thread rather than `sendAsync`. Ports: gateways 8091 and 8092, core 8080, Redis 16379.

Because every gateway renews the shared `conn:{id}` key, a crashed gateway's entry stays in the set as long as the consumer is connected elsewhere, not just 30 s. Publishing to its dead channel goes nowhere, so delivery is unaffected.

Run:

```
sudo docker --config /home/debian/.docker compose --profile lab9 up -d
DB_PASSWORD=app ./gradlew :service:installDist
S=service/build/install/service/bin/service
ulimit -n 65536
DB_PASSWORD=app $S -P:lab9.role=gateway -P:lab9.gatewayId=gw1 -P:ktor.deployment.port=8091 &
DB_PASSWORD=app $S -P:lab9.role=gateway -P:lab9.gatewayId=gw2 -P:ktor.deployment.port=8092 &
DB_PASSWORD=app $S -P:lab9.role=core &
./gradlew :service:lab9Client -Plab9Args="connections=5000 consumers=4000 ports=8091,8092 duration=120"
sudo docker --config /home/debian/.docker compose --profile tools run --rm k6 run -o experimental-prometheus-rw /scripts/lab9.js
```

Experiments (switch the core without restarting; `curl -X PUT 'localhost:8080/lab9/routing?value=blind|registry|user'`):

1. One gateway: client `ports=8091`, routing `blind`. Delivered equals published.
2. Two gateways, naive: client `ports=8091,8092`, routing `blind`. About half is lost.
3. Registry: routing `registry`. Delivered equals published again.
4. Multiple devices: `connections=8000 consumers=4000`; each consumer's second stream is on the other gateway, so delivered is about twice published.
5. Crash: `kill -9` the gw1 pid mid-run. Run with `curl -X PUT 'localhost:8092/lab9/replay?enabled=false'` first (gaps), then `enabled=true` (no gaps). Restart gw1 for the next run.
6. Per-user channels: start gateways with `-P:lab9.channels=user`, routing `user`; watch `sudo docker --config /home/debian/.docker compose exec redis-lab9 redis-cli PUBSUB NUMSUB user:1` and the Redis CPU panel.

Lint: `./gradlew :service:detekt :service:detektMain`. Test: `./gradlew :service:test`.
