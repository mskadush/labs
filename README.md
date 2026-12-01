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

## Lab 2: caching and stale reads across instances

Adds `redis` and `redis-exporter` (profile `lab2`), the routes `GET /disputes/{id}` and `POST /disputes/{id}/status`, the cache under `service/src/main/kotlin/labs/lab2`, `load/lab2.js`, `ops/lab2-race.sh` and the Grafana dashboard "Scaling labs: Lab 2 caching" (http://localhost:13000). Prometheus scrapes 8080, 18081-18083 (8081 is taken on this box) and `redis-exporter:9121`.

Translations from the book:

| Book (Spring) | Here (Ktor) |
|---|---|
| `@Cacheable` / `@CacheEvict`, Spring cache manager | `DisputeService` read-through over a `DisputeCache`; `cache.mode` picks the implementation |
| spring-data-redis | Lettuce directly (`lettuce-core`), async commands awaited from coroutines |
| `transactionAware()` | the update evicts only after `commit()`, so the same effect |
| Cache hit metric | counter `cache.gets{result}` -> `cache_gets_total` |
| `--server.port=8081` | `-port=18081` (Ktor EngineMain), jar -> `installDist` start script |
| Lua script | the book's, plus one clause: an equal version lands when the marker has no body, otherwise the first read after an update could never refill |

Run (Redis and Postgres up, schema seeded as in Lab 0):

```
sudo docker --config /home/debian/.docker compose --profile lab2 up -d
./gradlew :service:installDist
export DB_PASSWORD=app CACHE_MODE=caffeine   # none | caffeine | redis | versioned | versioned-delete
for p in 18081 18082 18083; do service/build/install/service/bin/service -port=$p & done
sudo docker --config /home/debian/.docker compose --profile tools run --rm k6 run -o experimental-prometheus-rw /scripts/lab2.js
```

Experiments, in order:

1. Caffeine, one instance: start only 18081 and add `-e PORTS=18081` to the k6 command. High hit ratio, zero stale reads.
2. Caffeine, three instances: stale reads climb.
3. `CACHE_MODE=redis` on all three (restart them): stale reads drop to zero. The key is `dispute::{id}`, TTL 60 s.
4. Race: `ops/lab2-race.sh 18081` against redis mode prints STALE (the value stays until the TTL).
5. `CACHE_MODE=versioned`: the same script prints OK. `CACHE_MODE=versioned-delete` brings the race back.

`lab2.js` takes `-e PORTS=18081,18082`, `-e RATE=`, `-e DURATION=`, `-e HOST=`; Labs 5 and 6 reuse it. Test: `./gradlew :service:test`.

