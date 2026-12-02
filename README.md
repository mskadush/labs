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

## Lab 14: Swarm, Nomad and Kubernetes compared, with CPU pinning and noisy neighbours

Files only: nothing here was run on the build box. Experiments 1 to 5 run in Lima VMs on your Mac (one VM per orchestrator, 4 CPUs, 8 GiB); experiments 6 to 8 run on a homelab node, not in Lima, because a VM's "core 2" is not a physical core.

Everything is under `ops/lab14/`, plus `load/lab14.js`, `load/lab14-victim.js`, `ops/grafana/dashboards/lab14.json` and `ops/grafana/datasources/lab14.yml`.

| Path | What |
|---|---|
| `ops/lab14/Dockerfile` | the Ktor service on `eclipse-temurin:21-jdk` (has `curl` for the Swarm check); `--build-arg HEALTH_FAIL=true` makes the bad-rollout image |
| `ops/lab14/swarm/` | `stack.yaml` (web x3, postgres, redis, cAdvisor global, Prometheus) and its `prometheus.yml` (`dns_sd` on `tasks.web`) |
| `ops/lab14/nomad/` | `lab.nomad.hcl` (groups web, redis, postgres), `lb.nomad.hcl` (Traefik on `:8080` reading the Nomad catalogue), `obs.nomad.hcl` (Prometheus with `nomad_sd`), `cadvisor.nomad.hcl` |
| `ops/lab14/k8s/` | Deployment + Service per component, Ingress (k3s Traefik), Prometheus with RBAC, `optional/hpa.yaml` |
| `ops/lab14/lima/` | one Lima config per orchestrator (`user-v2` network, Prometheus forwarded to Mac ports 19091 swarm, 19092 nomad, 19093 k3s) |
| `ops/lab14/scripts/` | VM creation, node bootstrap, image loading, `exp.sh` (the experiment verbs) and `k6-vm.sh` |
| `ops/lab14/pinning/` | homelab: compose with aggressors, quota and cpuset overrides, Nomad jobs, k3s install, one run script per engine |

### Service changes

The service gets `GET /actuator/health` (200, or 500 when `HEALTH_FAIL=true`), kept at the book's path so the three engines use the book's probes. `DB_URL` can override the JDBC URL. Code: `service/src/main/kotlin/labs/lab14/HealthRoutes.kt`, one wiring line in `Application.kt`, two config keys. The per-instance requests panel uses `ktor_http_server_requests_seconds_count` (the Ktor name) and Prometheus's own `instance` label; no code label was needed.

### Part 1: experiments 1 to 5 (Mac + Lima)

Prerequisites on the Mac: Lima, Docker (to build and save the image), this repo under your home directory (Lima mounts it read-only into the VMs at the same path).

```bash
./gradlew :service:installDist
docker build -f ops/lab14/Dockerfile -t lab14-web:1 .
docker build -f ops/lab14/Dockerfile --build-arg HEALTH_FAIL=true -t lab14-web:bad .

# one VM per orchestrator (add swarm2 / nomad2 / k3s2 later for experiment 4)
for t in swarm nomad k3s; do ops/lab14/scripts/vm-create.sh $t; done
```

Bootstrap each VM (`S=ops/lab14/scripts`; the repo path is the same inside the VM):

```bash
limactl shell swarm -- $PWD/$S/node-swarm.sh init
limactl shell nomad -- $PWD/$S/node-nomad.sh server
limactl shell k3s   -- $PWD/$S/node-k3s.sh server
```

Load the images (no registry): Swarm and Nomad need Docker's image store, k3s needs containerd's.

```bash
for img in lab14-web:1 lab14-web:bad; do
  $S/load-image.sh swarm $img docker; $S/load-image.sh nomad $img docker; $S/load-image.sh k3s $img k3s
done
```

Start the Mac's Grafana from this repo's compose (`docker compose up -d grafana`; it is mapped to host port 13000 in `compose.yaml`, so http://localhost:13000) and open "Lab 14: orchestrators and noisy neighbours". The `Prometheus` selector at the top picks Lab14 Swarm, Nomad or k3s.

`exp.sh nomad deploy` also starts the Nomad support jobs (Traefik, Prometheus, cAdvisor) before the timed `lab` job.

Every experiment uses the same verbs, `E="limactl shell <vm> -- $PWD/ops/lab14/scripts"`, then `$E/exp.sh <tool> <verb>` and `$E/k6-vm.sh <tool>` (k6 runs inside the VM against the engine's own front door: Swarm routing mesh `:8080`, Nomad Traefik `:8080`, k3s Traefik `:80`, and writes to that VM's Prometheus, so `k6_*` series appear in the same datasource).

| # | Experiment | Steps (per engine, `<vm>` = swarm, nomad or k3s) | What it shows |
|---|---|---|---|
| 1 | First deploy | `exp.sh <tool> deploy` prints time to all healthy and lines of config | Swarm and Nomad block until healthy; k3s counts rollout status. Fill the "Install footprint" row too |
| 2 | Discovery under failure | `k6-vm.sh <tool> lab14.js` in one shell; in another `exp.sh <tool> kill` | k6 failed-request panel and the per-replica requests panel show how long until traffic stops reaching the dead replica |
| 3 | Scale out | during a k6 run: `exp.sh <tool> scale 10` | seconds to 10 ready; the requests-per-replica panel shows when new instances take traffic |
| 4 | Lose a node | create `<tool>2` (`vm-create.sh <tool> <tool>2`), join it (see below), load images, `exp.sh <tool> scale 6`, `exp.sh <tool> where`, then `limactl stop <tool>2` | time until replicas are back to full strength on the first VM |
| 5 | Bad rollout | `exp.sh <tool> bad-rollout` | Swarm and Nomad roll back by themselves; k3s stalls with old pods serving until `exp.sh k3s undo` |

Joining the second node (the init/server scripts print the exact line):

```bash
limactl shell swarm2 -- $PWD/$S/node-swarm.sh join <swarm-ip> <token>
limactl shell nomad2 -- $PWD/$S/node-nomad.sh client <nomad-server-ip>
limactl shell k3s2   -- $PWD/$S/node-k3s.sh agent <k3s-server-ip> <token>
```

Postgres, Redis and Prometheus are placed on the first VM (`role=data`: Swarm node label, Nomad `meta`, k3s node label), so stopping the second VM only loses web replicas. Stop the second VM, not the first.

Optional autoscaling: `kubectl apply -f ops/lab14/k8s/optional/hpa.yaml` (3 to 10 replicas at 50% CPU). Swarm has none. The separate Nomad Autoscaler is not built here.

Clean up between experiments: `exp.sh <tool> clean`.

### Part 2: experiments 6 to 8 (homelab node)

On the node: Docker, k6 image, this repo, and for the Nomad and k3s runs those tools installed. Build the same `lab14-web:1` image there.

```bash
cd ops/lab14/pinning
eval "$(./plan.sh)"     # prints RESERVED (core 0 threads), WEB_CPUS, DB_CPUS, AGGR_CPUS from lscpu: whole physical cores
lscpu -e                # check the CORE column against the plan
```

On the 6-core 5650G the plan gives core 0 to the OS, web one core, Postgres one core, the aggressor two cores, one core spare. The measurement tools (Prometheus, Grafana, cAdvisor, k6) are pinned to the reserved core so they do not disturb the result.

One command per run, `./<engine>.sh <6|7|8> <none|cpu|cache|mem|disk>`; it starts the victim in that mode, the aggressor, 5 minutes of 100 req/s from `load/lab14-victim.js`, then appends max and mean p99 to `results.csv`:

| Engine | Setup once | Run |
|---|---|---|
| Docker/Compose | none | `./docker.sh 6 cpu`, `./docker.sh 7 cpu`, `./docker.sh 8 cpu` |
| Nomad | add `nomad-client.hcl` to the client config (reserves core 0), import nothing (docker driver); start `docker compose up -d cadvisor prometheus grafana` here; for 7 set `AGGR_CPU_MHZ` to 1.5 x per-core MHz | `./nomad.sh 8 cpu` |
| k3s | `./k3s-install.sh` (static CPU manager, `full-pcpus-only`, core 0 reserved); `docker save lab14-web:1 \| sudo k3s ctr images import -`, same for `colinianking/stress-ng:latest`; Compose with `-f compose.yaml -f compose.k3s.yaml` for cAdvisor | `./k8s.sh 8 cpu` |

The three modes: 6 no isolation; 7 CPU quota on the aggressor only (Compose `cpus: 1.5`, Nomad `cpu_hard_limit`, k3s Guaranteed pod with 1500m so no cores are pinned); 8 pinned (Compose `cpuset`, Nomad `cores`, k3s Guaranteed with whole CPUs). Loop over `cpu cache mem disk` for each. `./verify.sh` prints each container's real cpuset and quota: run it during a pinned run, and for Nomad compare against `lscpu -e` (Nomad's `cores` counts logical CPUs; check it landed on both threads of a physical core).

The chart for "done": the dashboard panel "Victim p99 by experiment and aggressor" (needs the time range to cover all runs; the k6 series carry `exp` and `aggressor` labels). `results.csv` has the same numbers if the labels do not come through.

Expected: 6 hurts p99 most for cpu and disk; 7 throttles the aggressor (throttling panel climbs) but the victim still shares cores; 8 nearly removes the CPU aggressor's effect, while cache, mem and disk aggressors still hurt because cores are split but L3, memory bandwidth and the disk are not.

### Deviations from the book

- Service: the Ktor Lab 0 service (`/ping`), not the Lab 2 or Lab 1 service, which are not on this branch; `/ping` runs `SELECT 1` so Postgres is in the path. The health path is the book's `/actuator/health`, hand-written.
- Per-replica CPU and memory are 0.25 CPU and 512 MiB in all three files (book's snippet reserves 1 CPU per replica, which cannot place 10 replicas on a 4-CPU VM).
- Each engine runs its own Prometheus inside the VM (Swarm `dns_sd`, Nomad `nomad_sd`, k3s `kubernetes_sd`) so `instance` is per replica; Grafana on the Mac reads all three through Lima's port forwards.
- Stress runs last 6 minutes (the book's 5) so an aggressor started a few seconds before k6 outlasts it.
- Traefik tag `v3.2.3` for Nomad's load balancer and the k3s and Nomad patch versions are unverified: set `NOMAD_VERSION`, `K3S_VERSION` after checking the releases.
