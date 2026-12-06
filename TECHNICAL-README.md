# DriveHub LK: technical guide

> **New here?** Start with the overview in [README.md](README.md).
> This file is the hands-on guide: how to run every phase, what each part does, and how to fix what went wrong before.

A hands-on DevOps practice project. **DriveHub LK** is a multi-tenant driving-school platform: a public
marketplace, plus portals for students, schools, instructors and the platform admin.

This repo takes its existing modular-monolith backend and its frontend through Docker, local Kubernetes
and a small microservice split, **one change at a time**. Everything runs on one Mac, with no cloud account.

<br>

## Contents

1. [Repository map](#repository-map)
2. [Roadmap](#roadmap)
3. [Requirements](#requirements)
4. [Run the baseline](#run-the-baseline)
5. [Run the whole stack in Docker](#run-the-whole-stack-in-docker)
6. [Run it on Kubernetes](#run-it-on-kubernetes)
7. [CI](#ci)
8. [Ports on this machine](#ports-on-this-machine)
9. [Local environment cleanup, and how to get it back](#local-environment-cleanup-and-how-to-get-it-back)
10. [Troubleshooting log](#troubleshooting-log)
11. [Notes](#notes)

<br>

---

## Repository map

| Folder | What | Details |
|---|---|---|
| [backend/](backend/) | Spring Boot 4.1 API (Java 21, Spring Modulith, MySQL 8.4, Flyway) | [backend/README.md](backend/README.md) |
| [frontend/](frontend/) | Next.js 16 web app (mock mode or API mode) | [frontend/README.md](frontend/README.md) |
| [notification-service/](notification-service/) | Spring Boot 4.1 service that delivers SMS (RabbitMQ consumer, own DB) | [notification-service/README.md](notification-service/README.md) |
| [k8s/](k8s/) | Kustomize base + overlay, platform Helm values, cluster config, `up.sh` / `down.sh` | [k8s/README.md](k8s/README.md) |
| [.github/workflows/](.github/workflows/) | CI: tests, manifest validation, image builds | [ci.yml](.github/workflows/ci.yml) |
| [docs/](docs/) | Design notes | [docs/design.md](docs/phase3-design.md) |

<br>

---

## Roadmap

Each phase changes **one** thing, so when something breaks we know which change did it.

| Phase | Goal | Status |
|---|---|---|
| **0. Baseline** | Run the monolith, frontend and all tests unchanged on this Mac | ✅ Done |
| **1. Docker** | Container images for backend and frontend; the whole stack in Docker Compose | ✅ Done |
| **2. Kubernetes** (monolith) | The same stack on a local [kind](https://kind.sigs.k8s.io/) cluster: Deployments, Services, ConfigMaps, Secrets, MySQL StatefulSet, probes, Gateway API (Traefik). See [k8s/README.md](k8s/README.md) | ✅ Done |
| **3. Microservices** | Strangler-fig extraction of **notification-service** (RabbitMQ, transactional outbox, its own database). Identity stays in the core, and the Gateway API is our API gateway. See [docs/design.md](docs/phase3-design.md) | ✅ Done |
| **4. Operations** | Kustomize (base + overlay, generated config and secrets), Prometheus + Grafana with app metrics and alerts, frontend autoscaling, CI pipeline. See [k8s/README.md](k8s/README.md#observability-metrics-dashboards-alerts) | ✅ Done |
| **5. Cloud** | The same workloads on AWS EKS: an `overlays/aws`, a registry (ECR), managed MySQL (RDS), CI that deploys | ⏸️ On hold |

<br>

### Why only one service so far?

The backend has 14 modules, but they are tightly linked: `enrolment` uses 8 other modules, `portal` uses 11,
and their tables reference each other with foreign keys.

Splitting along every module would make a *distributed monolith*: every request would need many network
calls, with none of the benefits of independent services.

So we extract only parts with an **asynchronous** boundary:

- **SMS delivery** has one (the outbox), so it became notification-service.
- **Identity** doesn't: its sign-in changes other modules' data inside one database transaction.

<br>

---

## Requirements

| Tool | Version used |
|---|---|
| Docker Desktop | 29.x, about 8 GB of memory allocated |
| JDK | 21 |
| Node.js + pnpm | Node 20.9+ (24 used), pnpm 10 |
| kubectl | 1.36 |
| kind | 0.33 (Kubernetes 1.37 nodes) |
| Helm | 4.3 |

<br>

---

## Run the baseline

```bash
# 1. Backend: starts its own MySQL (Docker, host port 3307), migrates, seeds demo data, serves :8080
cd backend
./mvnw spring-boot:run

# 2. Frontend in API mode (second terminal): http://localhost:3000
cd frontend
pnpm install
pnpm dev:api
```

Sign in at <http://localhost:3000/login> with a demo account, for example the school owner:
`077 100 0001`, code `246810`. All accounts are listed in
[backend/README.md](backend/README.md#demo-data-and-sign-in-local-profile).

**Tests**

```bash
cd backend && ./mvnw verify                                   # needs Docker (Testcontainers)
cd frontend && pnpm lint && pnpm typecheck && pnpm test
```

<br>

---

## Run the whole stack in Docker

No JDK or Node needed, only Docker. The root [compose.yaml](compose.yaml) runs three containers:

```
 browser ──:3000──▶ frontend (Next.js server) ──http://backend:8080──┐
    │                                                                ▼
    └─────────────:8080 (API calls from the browser)──────────▶ backend (Spring Boot) ──mysql:3306──▶ mysql
                                                                                         (not published to the host)
```

```bash
cp .env.example .env              # once, then put real random values in it (commands are inside)
docker compose up -d --build      # build images, start everything, in dependency order
docker compose ps                 # all three should be "healthy"
open http://localhost:3000
```

<br>

### Everyday commands

| Command | What it does |
|---|---|
| `docker compose logs -f backend` | Follow one service's logs |
| `docker compose exec backend sh` | Shell inside the running container |
| `docker compose exec mysql sh -c 'mysql -udrivehub_app -p"$MYSQL_PASSWORD" drivehub'` | SQL prompt (MySQL is not published to the host) |
| `docker compose build backend && docker compose up -d backend` | Rebuild and restart one service after a code change |
| `docker compose down` | Stop and remove containers; **data is kept** in volume `drivehub-stack_mysql-data` |
| `docker compose down -v` | Also delete the database volume (fresh demo data on next start) |

<br>

### Images

| Image | Base | Size (compressed) | Notes |
|---|---|---|---|
| `drivehub/backend` | `eclipse-temurin:21-jre` | ~180 MB | Multi-stage Maven build; jar split into layers (libraries 73 MB, our code ~0.7 MB); runs as UID 10001; heap = 75% of the container memory limit |
| `drivehub/frontend` | `node:22-alpine` | ~85 MB | Next.js `standalone` output; runs as UID 10001 |
| `drivehub/notification-service` | `eclipse-temurin:21-jre` | ~145 MB | Same recipe as the backend |

<br>

### Configuration: one image, many environments

Configuration follows one rule: **the image is the same everywhere; the environment differs.**

- **Secrets** (DB password, JWT secret, NIC key) come from `.env` as environment variables.
- **Non-secret demo settings** live in the `demo` Spring profile
  ([application-demo.yml](backend/src/main/resources/application-demo.yml)).
- **The one exception** is the frontend's `NEXT_PUBLIC_API_URL`, which Next.js bakes into the browser bundle
  at build time (a build arg). Its default is the relative `/api/v1`, which works wherever one address serves
  both the site and the API (Kubernetes). Compose overrides it with `http://localhost:8080/api/v1`, because
  there the API is on another port.

<br>

---

## Run it on Kubernetes

```bash
k8s/up.sh          # kind cluster + platform (Traefik, metrics-server, Prometheus/Grafana) + the app
open http://localhost
k8s/down.sh        # delete the cluster (and its data)
```

The Kubernetes setup has its own guide, with architecture, everyday commands, a step-by-step debugging
order and exercises: **[k8s/README.md](k8s/README.md)**.

<br>

---

## CI

[.github/workflows/ci.yml](.github/workflows/ci.yml) runs on every push and pull request:

1. Backend and notification-service tests (with Testcontainers)
2. Frontend lint, typecheck, test and build
3. Kustomize render + schema validation of every manifest (kubeconform)
4. The three image builds

Nothing is pushed or deployed yet.

<br>

---

## Ports on this machine

| Port | Used by |
|---|---|
| 3000 | Frontend (dev server, or the `frontend` container) |
| 3306 | A separate Homebrew MySQL. **Not** used by this project |
| 3307 | MySQL for `./mvnw spring-boot:run` (container `drivehub-k8s-mysql-1`, from `backend/compose.yaml`) |
| 8080 | Backend API (`./mvnw spring-boot:run`, or the `backend` container) |
| 8081 | Adminer (database browser, `backend/compose.yaml` only) |
| 80 | The Kubernetes gateway (`k8s/up.sh`) |

The two Compose setups both use 3000 and 8080, so run one at a time.

<br>

---

### What was removed

| Item | Notes |
|---|---|
| kind cluster `drivehub` (3 node containers, their disks, network `kind`, kube context `kind-drivehub`) | All cluster data: MySQL/RabbitMQ volumes, Grafana, Prometheus history |
| Compose stacks `drivehub-stack` and `drivehub-k8s` (containers, networks, volumes `drivehub-stack_mysql-data`, `drivehub-k8s_mysql-data`) | Demo data is re-seeded on the next start |
| Our images: `drivehub/backend` (dev, 0.1.0–0.3.0), `drivehub/frontend` (dev, 0.1.0, 0.2.0), `drivehub/notification-service` (0.1.0, 0.2.0) | Rebuilt by `k8s/up.sh` or `docker compose up --build` |
| Pulled images: `eclipse-temurin:21-jdk`, `eclipse-temurin:21-jre`, `node:22-alpine`, `rabbitmq:4.2-management-alpine`, `adminer:5`, `kindest/node` (v1.37.0), `testcontainers/ryuk:0.14.0`, `ghcr.io/yannh/kubeconform:v0.7.0`, `curlimages/curl:8.11.1` | Downloaded again automatically when needed |
| Docker build cache (all of it was created by this project's builds) | First image builds are slow again (~13 min backend, ~3 min frontend on a slow line) |
| Homebrew: `kind` 0.33.0, `helm` 4.3.2, plus Helm's cache and repo list | `kubectl` was installed before this project and was kept |
| Build output inside the project: `frontend/node_modules`, `frontend/.next`, `frontend/out`, `backend/target`, `notification-service/target`, `k8s/overlays/local/secrets/` | Recreated by the build commands or `k8s/up.sh` |

**Kept on purpose**, because other projects share them: the Maven repository (`~/.m2`, ~640 MB) and the
pnpm store (`~/Library/pnpm/store`, ~2.1 GB). To trim them later: `pnpm store prune`, and delete old
versions under `~/.m2/repository`.

<br>

### Get it back (in this order)

```bash
# 0. Docker Desktop running, with about 8 GB of memory (Settings > Resources)

# 1. Tools
brew install kind helm

# 2. Check the code still builds and passes (downloads dependencies again)
(cd backend && ./mvnw verify)
(cd notification-service && ./mvnw verify)
(cd frontend && pnpm install && pnpm lint && pnpm typecheck && pnpm test)

# 3a. Docker Compose stack: http://localhost:3000
docker compose up -d --build

# 3b. OR the Kubernetes setup: http://localhost
docker compose down          # if 3a is running
k8s/up.sh                    # cluster, Traefik, metrics-server, Prometheus/Grafana, app (15-30 min the first time)
```

`k8s/up.sh` recreates the cluster, installs the platform charts at the pinned versions, builds the images
with the tags in `k8s/overlays/local/kustomization.yaml`, and writes `k8s/overlays/local/secrets/` from `.env`.

To remove it all again: `k8s/down.sh`, then `docker builder prune` and `docker image rm` for the images above.

<br>

---

## Troubleshooting log

Problems we actually hit, grouped by area, and how to fix them if they come back.

<br>

### Docker and Compose

| Symptom | Cause | Fix |
|---|---|---|
| Compose reuses a MySQL container from another project | Compose identifies a project by its `name:`; another project on this Mac was also called `drivehub` | `backend/compose.yaml` uses `name: drivehub-k8s`. Check with `docker inspect <container> --format '{{index .Config.Labels "com.docker.compose.project.working_dir"}}'` |
| `Communications link failure` when the backend starts | MySQL isn't up yet, or Docker Desktop isn't running | Start Docker Desktop, then `docker compose ps` in `backend/` |
| Port 3307 already in use | Another container publishes 3307 | `lsof -nP -iTCP:3307 -sTCP:LISTEN`, then stop that container |
| Port 8080 or 3000 already in use | The other setup (`./mvnw spring-boot:run`, `pnpm dev`) is still running | Stop it, or `lsof -nP -iTCP:8080 -sTCP:LISTEN` to find it |
| `required variable ... is missing a value` from `docker compose` | `.env` missing or incomplete | `cp .env.example .env` and fill it in |
| Backend container `unhealthy` | Usually it can't reach MySQL, or a secret is invalid (JWT < 32 bytes, NIC key not 32 bytes base64) | `docker compose logs backend`, look for the first `ERROR` / `Caused by` |

<br>

### Building images and the frontend

| Symptom | Cause | Fix |
|---|---|---|
| `pnpm install` in `docker build` fails with `ECONNRESET` / `ERR_SOCKET_TIMEOUT` | Slow internet + pnpm's 16 parallel downloads; on the Mac the pnpm store was already warm, so it never showed | `frontend/Dockerfile` uses `--network-concurrency=4` and longer fetch timeouts and retries. Just re-run: finished downloads stay in the BuildKit cache |
| First `docker build` of the backend takes 10+ minutes | Maven downloads every dependency into an empty cache inside the build | One-time cost. The `--mount=type=cache` keeps `~/.m2` between builds; an unchanged rebuild takes seconds |
| `next build` fails: `TypeError: Invalid URL` with input `/api/v1/...` | Server-side code got the relative browser URL; a server has no page to resolve it against | `SERVER_API_URL` in `frontend/src/lib/data/config.ts` falls back to an absolute URL |
| Home page returned 500 for most visitors under load; backend logged `429` | Server-side rendering calls the API from the frontend pod: every visitor shared that pod's rate-limit budget | `frontend/src/lib/data/public.ts` forwards the visitor's `X-Forwarded-For` (frontend 0.2.0) |

<br>

### Kubernetes

| Symptom | Cause | Fix |
|---|---|---|
| `kind load docker-image mysql:8.4` fails: `content digest ... not found` | Multi-platform image; Docker Desktop has only this Mac's platform locally, and kind imports all | `docker save --platform linux/arm64 mysql:8.4 -o m.tar && kind load image-archive m.tar --name drivehub` (`k8s/up.sh` does this) |
| Pods stuck in `ImagePullBackOff` on kind | The image was never loaded into the nodes | `k8s/up.sh` (or `kind load docker-image ... --name drivehub`) |
| Changed code, rebuilt, but the cluster still runs the old version | Same tag, so the Deployment spec didn't change and the pods weren't replaced | Give the build a new tag in `k8s/overlays/local/kustomization.yaml`; or `kubectl -n drivehub rollout restart deployment/backend` |
| http://localhost answers `404 page not found` (plain text) | That's Traefik with no matching route: the HTTPRoute is missing or not accepted | `kubectl -n drivehub get httproute drivehub -o yaml`, check `status` |
| `kubectl logs deploy/backend` shows nothing for a request you just made | With a pod terminating, `deploy/...` may pick the old pod (`Found 2 pods, using ...`) | `kubectl get pods`, then `kubectl logs <the new pod>`; or `kubectl logs -l app.kubernetes.io/name=backend --prefix` |
| `kubectl apply` says `configured` for a resource you didn't change | Only its last-applied annotation was rewritten | `kubectl diff -k k8s/overlays/local` shows real changes; check pod ages before worrying |
| Changing one value in `.env` restarted MySQL and RabbitMQ | One Secret for everything: a new hash re-rolls every pod that references it | One Secret per purpose (`k8s/overlays/local/kustomization.yaml`) |

<br>

### Messaging and microservices

| Symptom | Cause | Fix |
|---|---|---|
| A message nobody could receive was marked `sent` (relay test passed alone, failed with others) | Race: Spring AMQP's `ReturnsCallback` runs on another thread and can arrive after the publisher confirm | `OutboxRelay` uses correlated confirms: the "returned" flag is guaranteed to be set before the confirm completes |
| After switching `DRIVEHUB_NOTIFICATIONS_DELIVERY`, a message went out the "old" way | During a rolling update old and new pods run side by side, and both poll the outbox | Expected and safe (SKIP LOCKED: exactly one sends it). Use `strategy: Recreate` when an overlap is not acceptable |
| notification-service rejects every message to the DLQ | The core's message doesn't match the contract (field renamed?) | `rabbitmqctl list_queues`, inspect the DLQ in the management UI, compare with [docs/design.md](docs/phase3-design.md) section 4 |

<br>

### Monitoring and operations

| Symptom | Cause | Fix |
|---|---|---|
| Grafana restarts every few minutes, one pod uses ~9 CPU cores | Without a volume, each start re-creates its internal DB (slow migrations); the liveness probe killed it first, and it started over | `monitoring-values.yaml`: `persistence.enabled: true` and a more lenient `livenessProbe` |
| `helm upgrade --install ... --wait` fails with `Progress deadline exceeded` | Images still downloading (slow line); Kubernetes keeps going, Helm stopped waiting | `kubectl get events` on the pod; when it's Running, re-run the same `helm upgrade` to mark the release deployed |

<br>

---

## Notes

- `.env` files and real secrets are git-ignored; commit only `*.example` templates.
- `frontend/.github/workflows/deploy-pages.yml` (GitHub Pages demo) is **not run** by GitHub in this layout:
  workflows only run from the root `.github/workflows/`. Move it there (and set its working directory to
  `frontend`) if you want the static demo published.
