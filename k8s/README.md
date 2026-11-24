# DriveHub on local Kubernetes (kind)

The same three containers as `compose.yaml` (MySQL, backend, frontend), now on a 3-node Kubernetes
cluster on this Mac, reached at **http://localhost**.

```
 browser ──http://localhost:80──▶ kind node port 30080
                                      │
                         ┌────────────▼─────────────┐   namespace: traefik  (platform)
                         │ Traefik  (Gateway "traefik-gateway", listener "web")
                         └────┬───────────────┬─────┘
           HTTPRoute "drivehub": /api, /swagger-ui, /v3/api-docs   │  everything else
                              ▼                                    ▼
                   Service backend:8080               Service frontend:3000     namespace: drivehub (app)
                              │                                    │
                   Deployment backend (1 pod) ◀── API_URL ── Deployment frontend (2 pods)
                              │  jdbc:mysql://mysql:3306
                   Service mysql (headless) ──▶ StatefulSet mysql (mysql-0) ──▶ PVC data-mysql-0 (2Gi)
```

## Start, update, stop

```bash
k8s/up.sh                 # first time: creates the cluster (~2 min) + everything; later: rebuild + redeploy
SKIP_BUILD=1 k8s/up.sh    # only re-apply the YAML (after editing k8s/app/*.yaml)
k8s/down.sh               # delete the cluster and ALL its data
```

Requirements: Docker Desktop running, `kind`, `kubectl`, `helm`, and the root `.env` (see `.env.example`).
Stop the Docker Compose stack first if it is running (`docker compose down`); they don't share ports,
but both use memory.

## Files

| File | What |
|---|---|
| [kind-config.yaml](kind-config.yaml) | Cluster: 1 control-plane + 2 workers; host port 80 → NodePort 30080 |
| [platform/traefik-values.yaml](platform/traefik-values.yaml) | Helm settings for Traefik, the Gateway API controller (cluster entry point) |
| [app/00-namespace.yaml](app/00-namespace.yaml) | Namespace `drivehub`, Pod Security level `restricted` |
| [app/10-mysql.yaml](app/10-mysql.yaml) | Headless Service + StatefulSet + volume claim |
| [app/20-backend.yaml](app/20-backend.yaml) | ConfigMap + Deployment + Service |
| [app/30-frontend.yaml](app/30-frontend.yaml) | Deployment (2 replicas) + Service |
| [app/40-routes.yaml](app/40-routes.yaml) | HTTPRoute: URL paths → Services |
| [up.sh](up.sh) / [down.sh](down.sh) | The whole setup in one command, and its teardown |

The Secret `drivehub-secrets` has no YAML file: `up.sh` creates it from the root `.env`, so secret values
never sit in a file that could be committed.

## Concepts used, in one line each

| Resource | Why it is here |
|---|---|
| **Pod** | One running instance of a container (plus its volumes). Disposable: never fix a pod, replace it |
| **Deployment** | Keeps N identical pods running and replaces them gradually on every change (rolling update) |
| **StatefulSet** | Like a Deployment, but each pod keeps its name (`mysql-0`) and its own disk |
| **Service** | Stable DNS name + virtual IP in front of a changing set of pods (`backend:8080`) |
| **ConfigMap / Secret** | Configuration injected as environment variables; the image stays the same everywhere |
| **PersistentVolumeClaim** | "I need 2 GiB of disk"; the StorageClass creates the actual volume |
| **Probes** | startup = "started yet?", readiness = "send me traffic?", liveness = "restart me?" |
| **requests / limits** | requests = what the scheduler reserves; memory limit = OOM-kill line |
| **Gateway / HTTPRoute** | Gateway API: the entry point (platform-owned) and the path rules (app-owned) |
| **Pod Security Admission** | Namespace label that rejects pods running as root or with extra privileges |

## Everyday commands

```bash
kubectl -n drivehub get pods -o wide                 # what runs where
kubectl -n drivehub get all,pvc,httproute            # everything in the app namespace
kubectl -n drivehub logs deploy/backend -f           # follow logs (any pod of the Deployment)
kubectl -n drivehub logs <pod> --previous            # logs of the container that crashed before this one
kubectl -n drivehub describe pod <pod>               # config, probe results, EVENTS at the bottom
kubectl -n drivehub get events --sort-by=.lastTimestamp | tail -20
kubectl -n drivehub exec -it deploy/backend -- sh    # shell inside a container
kubectl -n drivehub port-forward svc/backend 8080    # reach an internal Service from the Mac (localhost:8080)
kubectl -n drivehub exec -it mysql-0 -- sh -c 'mysql -udrivehub_app -p"$MYSQL_PASSWORD" drivehub'

kubectl -n drivehub rollout restart deployment/backend   # new pods, zero downtime (e.g. after a ConfigMap change)
kubectl -n drivehub rollout history deployment/backend
kubectl -n drivehub rollout undo deployment/backend      # back to the previous version
kubectl -n drivehub scale deployment/frontend --replicas=3
```

## When something is wrong: the debugging order

1. `kubectl -n drivehub get pods`: look at **STATUS** and **RESTARTS**.
2. `kubectl -n drivehub describe pod <pod>`: read **Events** at the bottom. It says *why*:
   image not found, probe failed, OOMKilled, unschedulable (not enough memory), rejected by Pod Security.
3. `kubectl -n drivehub logs <pod>` (add `--previous` if it restarted): the application's own error.
4. Network: `kubectl -n drivehub get endpointslices`. A Service with no endpoints means no Ready pod
   matches its selector (labels wrong, or readiness failing).
5. Routing: `kubectl -n drivehub get httproute drivehub -o yaml`, then read `status.parents[].conditions`.

| STATUS | Usual cause | Look at |
|---|---|---|
| `Pending` | No node has enough free CPU/memory for the *requests*, or the volume can't bind | `describe pod` events; `kubectl describe nodes` (Allocated resources) |
| `ErrImagePull` / `ImagePullBackOff` | Image isn't on the node (forgot `kind load`) or the tag is wrong | `docker exec drivehub-worker crictl images` |
| `CrashLoopBackOff` | The app starts and exits (bad config, DB unreachable, missing secret) | `logs --previous` |
| `Running` but `0/1` READY | Readiness probe failing (e.g. the database is down) | `describe pod` → probe failures |
| `OOMKilled` (in describe) | Used more memory than its limit | raise `limits.memory`, or lower heap |
| `CreateContainerConfigError` | A referenced ConfigMap/Secret key doesn't exist | `describe pod` events |

## What we verified

- Pod Security `restricted`: all pods (including MySQL, started directly as UID 999) are accepted.
- Rolling restart of the only backend pod under continuous traffic: **305/305 requests OK**.
- `kubectl delete pod mysql-0`: recreated with the same name and disk; data intact (40 students);
  ~10 s of API errors during the outage; backend **not** restarted (liveness doesn't check the DB, by design).
- `/actuator/**` is not reachable from outside; Swagger UI is, at http://localhost/swagger-ui.html.

## Exercises (try these yourself)

1. **Scale and spread.** `kubectl -n drivehub scale deployment/backend --replicas=2`, then
   `get pods -o wide`. Which nodes? Then `docker stop drivehub-worker2` (a node "dies"): watch
   `kubectl get pods -o wide -w` for a few minutes. What happens, and how long does it take? `docker start drivehub-worker2` after.
2. **Make the spread a rule.** In `30-frontend.yaml` change `whenUnsatisfiable` to `DoNotSchedule`,
   `SKIP_BUILD=1 k8s/up.sh`, then scale the frontend to 3. Why is one pod `Pending`?
3. **Break it on purpose.** Set the backend's memory limit to `300Mi`, apply, and find the reason
   for the failure using only the debugging order above. Then put it back.
4. **Roll back.** Change `SPRING_PROFILES_ACTIVE` in the ConfigMap to `nonexistent`, apply,
   `rollout restart`. Does the old pod keep serving? Why? (Hint: `maxUnavailable: 0`.) Fix and restart.
5. **Desired state wins.** `kubectl -n drivehub scale deployment/frontend --replicas=5`, then
   `SKIP_BUILD=1 k8s/up.sh`. How many replicas now, and why? This is why manual changes don't last.
