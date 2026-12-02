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

## Lab 10: media uploads, presigned URLs, renditions and the cleanup race

Code in `labs.lab10`, migration `V1000__media.sql`, dashboard "Scaling labs: Lab 10 media", k6 script `load/lab10-upload.js`, helper scripts in `ops/lab10/`.

Translations from the book:

| Book (Spring) | Here (Ktor) |
|---|---|
| `V3__media.sql` | `V1000__media.sql`; `media_jobs` also gets `created_at`, which feeds `media_time_to_ready_seconds` |
| `application.yml` S3 settings | `media {}` in `application.conf`; the secret is the `MINIO_SECRET` alias only (`MINIO_SECRET=minio123`) |
| `@Scheduled` reaper, cleanup, gauges | coroutine loops in one supervised scope that stops with the application |
| Gauge that runs a count query | Gauge over a count refreshed every 500 ms: a gauge callback must not hit the database |
| duplicate webhook, 0 rows: delete orphan | the object is deleted only if the post row is gone; a redelivered event for a live post is left alone |

Host differences:

- The `minio/minio:RELEASE.2024-10-13T13-34-11Z` image is NOT on this box (`pull_policy: never`). The MinIO experiments wait for it.
- MinIO data bind-mounts `/workspace/skadush/lab-data/lab10/minio` (root has 13 GB free); create it first with `mkdir -p`.
- `k6-host` writes to Prometheus at `localhost:19090`, because 9090 is taken here.
- ffmpeg is the host's `/usr/bin/ffmpeg` (the worker runs inside the service).

Run (compose command as in Lab 0, shortened to `DC` here):

```
DC="sudo docker --config /home/debian/.docker compose"
mkdir -p /workspace/skadush/lab-data/lab10/minio
DB_PASSWORD=app MINIO_SECRET=minio123 ./gradlew :service:run          # service first: the webhook must answer
$DC --profile lab10 up -d minio
ops/lab10/minio-init.sh                                               # bucket, webhook event, anonymous download
ops/lab10/make-samples.sh                                             # load/samples/sample.jpg and sample.mp4
$DC --profile tools run --rm k6 run -e KIND=image -e API=http://host.docker.internal:8080 /scripts/lab10-upload.js   # every PUT fails: SignatureDoesNotMatch
$DC --profile tools run --rm k6-host run -o experimental-prometheus-rw -e KIND=image -e RATE=20 /scripts/lab10-upload.js
```

Experiment 4: `-e KIND=video -e RATE=200` on `k6-host`, with `media.worker.videoWorkers` 2 and then 4 (`-P:media.worker.videoWorkers=4` after `--args`, or edit `application.conf`). Experiment 5: `kill -9` the service mid-transcode, restart it, and watch the job return after `media.jobs.lockTimeoutSeconds` (300 s; pass `-P:media.jobs.lockTimeoutSeconds=30` to shorten). Experiment 6: open `ops/lab10/hls-demo.html` in Chrome with a video post id.

`ops/lab10/export-post-ids.sh` writes `load/post-ids.json`, the READY image posts that Lab 13 reads.

Smoke without MinIO: `./gradlew :service:installDist`, then `ops/lab10/smoke.sh`. It checks the ffmpeg renditions on a local sample, the `SKIP LOCKED` claim, the reaper SQL and the service's post, webhook and retry-to-FAILED path, in scratch databases. Blocked until the image exists: the presigned upload itself, the real MinIO webhook and the worker's S3 round trip.

Test: `./gradlew :service:test`. Lint: `./gradlew :service:detekt :service:detektMain`.

## Lab 13: a self-hosted CDN with fake regions

Origin is Lab 10's MinIO (bucket `media`, treated as Cape Town). Three nginx edges (`edge-cpt`, `edge-lag`, `edge-sao`) reach it through Toxiproxy ports 20001/20002/20003 with 2/80/150 ms latency. `lb-sao` (HAProxy) sends Sao Paulo clients to `edge-sao` and falls back to `edge-cpt` through proxy `sao-to-cpt` (:21080, 150 ms). Three k6 containers (`k6-cpt`, `k6-lag`, `k6-sao`) are the regional clients; Pumba adds the 15 ms +- 5 ms last mile.

Host differences: image `nginx:1.27.4-alpine` (the mirror tag; book says `nginx:1.27`). All images use `pull_policy: never`; `haproxy:3.0`, `gaiaadm/pumba:0.10.1` and `gaiadocker/iproute2` must be on the box first. The toxiproxy block is the Lab 8 one, unchanged. MinIO got `MINIO_PROMETHEUS_AUTH_TYPE: public`, and `ops/prometheus.yml` has a `minio` job on `/minio/v2/metrics/cluster`. HAProxy uses Docker's resolver (`resolvers docker`, `init-addr libc,none`) so it starts and recovers while an edge is down. `ops/lab13/smoke.sh` checks the wiring, the edge config and the failover (and MISS then HIT when the MinIO image exists). Edge healthchecks and in-container fetches use `127.0.0.1`, because busybox `wget` resolves `localhost` to `::1`; the template also listens on `[::]:80`. The edge template has an extra `${CACHE_LOCK}` variable (default `on`) for experiment 3. Dashboard: `ops/grafana/dashboards/lab13.json` (Grafana http://localhost:13000). No Kotlin in this lab.

```
DC="sudo docker --config /home/debian/.docker compose"
mkdir -p /workspace/skadush/lab-data/lab10/minio
$DC --profile lab13 up -d minio toxiproxy            # Lab 10 data must exist; run Lab 10 first for READY posts
ops/lab10/export-post-ids.sh                         # writes load/post-ids.json
ops/lab13/wire-toxiproxy.sh                          # the four links
$DC --profile lab13 up -d edge-cpt edge-lag edge-sao lb-sao
$DC --profile lab13 up -d k6-cpt k6-lag k6-sao       # 10 min at 50 req/s each
ops/lab13/pumba.sh delay                             # last mile 15 +- 5 ms on every scaling-labs-k6-* container
```

Start Pumba after the k6 containers exist (it matches running containers). `ops/lab13/pumba.sh stop` removes it.

1. No CDN: `$DC --profile lab13 run -d --rm -e TARGET=http://toxiproxy:20001 k6-cpt`, likewise `:20002` for `k6-lag`, `:20003` for `k6-sao`. p95 sorts by distance.
2. Cold to warm: run the default `up -d k6-*`; watch the hit-ratio panel climb and p95 fall.
3. Thundering herd: `CACHE_LOCK=off $DC --profile lab13 up -d --force-recreate edge-cpt edge-lag edge-sao`, upload a new post, `for e in edge-cpt edge-lag edge-sao; do $DC exec -T $e wget -qO /dev/null http://127.0.0.1/media/<id>/w640.webp & done; wait`; read `minio_s3_requests_total` (origin panel). Repeat with `CACHE_LOCK=on`: one origin request per edge.
4. Origin outage: `$DC stop minio`; cached objects keep serving STALE/HIT, uncached ones fail. `$DC start minio`.
5. Edge failover: `$DC stop edge-sao`, HAProxy marks it down in about 2 s; p95 for `sao` jumps about 150 ms and the "which edge served Sao Paulo" panel shifts to `cpt`. `$DC start edge-sao`: traffic returns, cache is cold.
6. Jitter and loss: `ops/lab13/pumba.sh jitter` then `ops/lab13/pumba.sh loss`; p99 moves far more than p95. Play the Lab 10 HLS demo through an edge (`ops/lab10/hls-demo.html`, point it at an edge URL).
7. Cache-key leak: in the edge template add to `location /api/` `proxy_cache media; proxy_ignore_headers Cache-Control; proxy_cache_valid 200 1m;`, recreate the edges, fetch `/api/me` with two different tokens through one edge; the second gets the first's body. Remove the lines again.
8. Updating content: overwrite one post's `w640.webp` in MinIO at the same key: edges serve the old image. Write it under a new versioned name instead: instant.

Open: the proxy port range 20001-20003 and 21080 live inside the toxiproxy container only; the host gets just :8474.
