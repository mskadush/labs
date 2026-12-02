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
