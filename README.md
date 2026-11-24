# DriveHub LK: from monolith to microservices on Kubernetes

A hands-on DevOps practice project. DriveHub LK is a multi-tenant driving-school platform
(public marketplace, plus portals for students, schools, instructors and the platform admin).
This repo takes its existing modular-monolith backend and its frontend through Docker, local
Kubernetes and a small microservice split, one change at a time. Everything runs on one Mac,
with no cloud account.

| Folder | What | Details |
|---|---|---|
| [backend/](backend/) | Spring Boot 4.1 API (Java 21, Spring Modulith, MySQL 8.4, Flyway) | [backend/README.md](backend/README.md) |
| [frontend/](frontend/) | Next.js 16 web app (mock mode or API mode) | [frontend/README.md](frontend/README.md) |

## Roadmap

Each phase changes **one** thing, so when something breaks we know which change did it.

| Phase | Goal | Status |
|---|---|---|
| 0. Baseline | Run the monolith, frontend and all tests unchanged on this Mac | Done |
| 1. Docker | Container images for backend and frontend; whole stack in Docker Compose | Next |
| 2. Kubernetes (monolith) | Same stack on a local [kind](https://kind.sigs.k8s.io/) cluster: Deployments, Services, ConfigMaps, Secrets, MySQL StatefulSet, probes, Ingress | Planned |
| 3. Microservices | Strangler-fig extraction: API gateway, notification-service (RabbitMQ events), identity-service; the rest stays as core-service; a database per service | Planned |
| 4. Operations | Kustomize/Helm, autoscaling, Prometheus + Grafana, CI that builds images | Planned |
| 5. Cloud | The same workloads on AWS EKS | Later |

**Why not one service per module?** The backend has 14 modules, but they are tightly linked:
`enrolment` uses 8 other modules, `portal` uses 11, and their tables reference each other with
foreign keys. Splitting along every module would make a *distributed monolith*: every request
would need many network calls, with none of the benefits of independent services. We extract
only the parts with clean boundaries.

## Requirements

| Tool | Version used | Needed from |
|---|---|---|
| Docker Desktop | 29.x, about 8 GB of memory allocated | Phase 0 |
| JDK | 21 | Phase 0 |
| Node.js + pnpm | Node 20.9+ (24 used), pnpm 10 | Phase 0 |
| kubectl | 1.36 | Phase 2 |
| kind | latest | Phase 2 |

## Run the baseline (Phase 0)

```bash
# 1. Backend: starts its own MySQL (Docker, host port 3307), migrates, seeds demo data, serves :8080
cd backend
./mvnw spring-boot:run

# 2. Frontend in API mode (second terminal): http://localhost:3000
cd frontend
pnpm install
pnpm dev:api
```

Sign in at <http://localhost:3000/login> with a demo account (for example school owner
`077 100 0001`, code `246810`). Account list: [backend/README.md](backend/README.md#demo-data-and-sign-in-local-profile).

Tests:

```bash
cd backend && ./mvnw verify                                   # needs Docker (Testcontainers)
cd frontend && pnpm lint && pnpm typecheck && pnpm test
```

### Ports on this machine

| Port | Used by |
|---|---|
| 3000 | Frontend (Next.js) |
| 3306 | A separate Homebrew MySQL. **Not** used by this project |
| 3307 | This project's MySQL (Docker container `drivehub-k8s-mysql-1`) |
| 8080 | Backend API |
| 8081 | Adminer (database browser) |

## Troubleshooting log

Problems we hit, and how to fix them if they come back.

| Symptom | Cause | Fix |
|---|---|---|
| Compose reuses a MySQL container from another project | Compose identifies a project by its `name:`; another project on this Mac was also called `drivehub` | `backend/compose.yaml` uses `name: drivehub-k8s`. Check with `docker inspect <container> --format '{{index .Config.Labels "com.docker.compose.project.working_dir"}}'` |
| `Communications link failure` when the backend starts | MySQL isn't up yet, or Docker Desktop isn't running | Start Docker Desktop, then `docker compose ps` in `backend/` |
| Port 3307 already in use | Another container publishes 3307 | `lsof -nP -iTCP:3307 -sTCP:LISTEN`, then stop that container |

## Notes

- `.env` files and real secrets are git-ignored; commit only `*.example` templates.
- `frontend/.github/workflows/` is not run by GitHub from a subfolder: in a single repo, workflows
  must live in the root `.github/workflows/`. We set up CI in Phase 4.
