# DriveHub on local Kubernetes (kind)

DriveHub on a 3-node Kubernetes cluster on this Mac, reached at **http://localhost**: the core API,
the frontend, notification-service, MySQL and RabbitMQ.

```
 browser ──http://localhost:80──▶ kind node port 30080
                                      │
                         ┌────────────▼─────────────┐   namespace: traefik  (platform)
                         │ Traefik  (Gateway "traefik-gateway", listener "web")
                         └──┬──────────────┬────────────────┬──┘
   HTTPRoute "drivehub":    │ /api/v1/notifications    │ /api, /swagger-ui,  │ everything else
                            ▼                          ▼ /v3/api-docs        ▼
            Service notification-service   Service backend:8080     Service frontend:3000   namespace: drivehub
                            │                          │                     │
      Deployment notification-service (2) ◀─┐  Deployment backend (1) ◀─API_URL─ Deployment frontend (2)
                            │               │          │   OutboxRelay
                            │     queue notification-service.sms ◀─sms.requested── exchange drivehub.notifications
                            │               └──── StatefulSet rabbitmq (rabbitmq-0) ◀──┘ (PVC 1Gi)
                            │                          │
                            └─ db "notifications" ─┐   │ db "drivehub"
                                                   ▼   ▼
                               StatefulSet mysql (mysql-0) ──▶ PVC data-mysql-0 (2Gi)
                                 users: notification_svc → notifications only, drivehub_app → drivehub only
```

Phase 3 extracted SMS delivery into **notification-service** (design: [../docs/phase3-design.md](../docs/phase3-design.md)).

## Start, update, stop

```bash
k8s/up.sh                 # first time: cluster + platform + app (~15-30 min on a slow line); later: rebuild + redeploy
SKIP_BUILD=1 k8s/up.sh    # only re-apply (after editing YAML or config)
k8s/down.sh               # delete the cluster and ALL its data

# The app alone, with Kustomize (what up.sh runs in step 5):
kubectl kustomize k8s/overlays/local      # print the final YAML: what would be applied
kubectl diff -k k8s/overlays/local        # what would CHANGE in the cluster (nothing = no drift)
kubectl apply -k k8s/overlays/local
```

Requirements: Docker Desktop running, `kind`, `kubectl`, `helm`, and the root `.env` (see `.env.example`).
Stop the Docker Compose stack first if it is running (`docker compose down`); both use memory.

**Releasing a change:** rebuild, give the image a **new tag** in
[overlays/local/kustomization.yaml](overlays/local/kustomization.yaml) (`images:`), run `k8s/up.sh`.
That file is the one place versions live; `up.sh` reads the tags from it.

## Files (Kustomize: base + overlays)

```
k8s/
  kind-config.yaml              the cluster: 1 control-plane + 2 workers, localhost:80 -> NodePort 30080
  platform/                     Helm values for what the platform team installs once per cluster
    traefik-values.yaml           Gateway API controller (entry point)
    metrics-server-values.yaml    live CPU/memory (kubectl top, autoscaling)
    monitoring-values.yaml        Prometheus + Grafana (kube-prometheus-stack)
  base/                         the app, the same in every environment: no tags, no secrets
    kustomization.yaml            resource list + generated ConfigMaps
    00-namespace.yaml             namespace drivehub, Pod Security "restricted"
    10-mysql.yaml                 headless Service + StatefulSet + volume claim
    15-rabbitmq.yaml              Service + StatefulSet + volume claim
    20-backend.yaml               Deployment + Service
    25-notifications-db.yaml      Job: database "notifications" and its own user
    30-frontend.yaml              Deployment (replicas set by the autoscaler) + Service
    35-notification-service.yaml  Deployment (2) + Service
    40-routes.yaml                HTTPRoute: paths -> Services (our API gateway)
    50-monitoring.yaml            ServiceMonitors (what Prometheus scrapes) + PrometheusRule (alerts)
    60-autoscaling.yaml           HorizontalPodAutoscaler for the frontend
    config/*.env, rabbitmq.conf   settings -> ConfigMaps with a content hash in their name
    dashboards/drivehub.json      Grafana dashboard as code
  overlays/local/               this Mac's kind cluster
    kustomization.yaml            namespace, image TAGS, demo profile, secrets
    secrets/*.env                 written by up.sh from the root .env (git-ignored)
  up.sh / down.sh               the whole setup in one command, and its teardown
```

**Generated names.** ConfigMaps and Secrets are generated with a hash of their content in the name
(`backend-config-25m8kh69dc`), and Kustomize rewrites every reference. Change a value, and the name changes,
so the pod template changes, so the pods roll **automatically**. That also means everything referencing a
Secret restarts when it changes, which is why there is one Secret per purpose
(`mysql-credentials`, `rabbitmq-credentials`, `backend-secrets`, `notifications-db-credentials`): a new JWT
secret restarts only the backend, never the database. Kustomize doesn't delete the old copies; remove
unreferenced ones now and then (`kubectl -n drivehub get cm,secret`).

**Changing a password of MySQL or RabbitMQ** in `.env` does *not* change the password inside the database:
`MYSQL_PASSWORD` and `RABBITMQ_DEFAULT_PASS` are only read when the data directory is first created. Change
it in the server first (`ALTER USER`, `rabbitmqctl change_password`), then in `.env`, then run `up.sh`.

## Observability: metrics, dashboards, alerts

```bash
kubectl -n monitoring port-forward svc/monitoring-grafana 3001:80                       # http://localhost:3001
kubectl -n monitoring port-forward svc/monitoring-kube-prometheus-prometheus 9090       # http://localhost:9090
kubectl top pods -n drivehub                                                            # live CPU/memory (metrics-server)
kubectl -n drivehub get hpa frontend -w                                                 # autoscaler at work
```

Grafana user `admin`, password `GRAFANA_ADMIN_PASSWORD` from `.env`. Dashboards → **DriveHub overview**
(traffic, latency p50/p95/p99, errors, the SMS pipeline, queue depth, JVM heap, autoscaling, restarts),
plus the stack's built-in Kubernetes dashboards (*Kubernetes / Compute Resources / Namespace (Pods)*).
Admin UIs stay off the public gateway on purpose: reach them through `port-forward`.

| Metric (Prometheus name) | From | Meaning |
|---|---|---|
| `drivehub_outbox_oldest_due_seconds` | core | Age of the oldest SMS not yet handed over. 0 when healthy |
| `drivehub_outbox_queued` | core | How many are waiting |
| `drivehub_sms_{received,delivered,retried,failed,duplicates,rejected}_total` | notification-service | Pipeline counters |
| `rabbitmq_queue_messages_ready{queue=...}` | RabbitMQ | Queue depth (per queue) |
| `http_server_requests_seconds_*` | both | Spring's request metrics (rate, errors, latency histogram) |

Alerts ([50-monitoring.yaml](base/50-monitoring.yaml)) are visible in Prometheus under *Alerts*
(no Alertmanager locally, so nothing is sent anywhere): `SmsDeliveryStuck`, `SmsDeadLettered`,
`SmsDeliveryFailing`, `ApiHighErrorRate`. They alert on **symptoms users feel** ("an SMS has waited 2
minutes"), not on causes, so one alert covers every cause.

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
| **Job** | Runs a pod to completion once (the database set-up), instead of keeping it running |
| **Kustomize** | Base + overlays: the same YAML for every environment, with per-environment tags, settings and secrets |
| **HorizontalPodAutoscaler** | Changes a Deployment's replica count from live CPU (metrics-server) |
| **ServiceMonitor / PrometheusRule** | "Scrape this Service" and "alert on this query", as Kubernetes resources |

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

# RabbitMQ
kubectl -n drivehub exec rabbitmq-0 -- rabbitmqctl list_queues name type messages_ready messages_unacknowledged consumers
kubectl -n drivehub port-forward svc/rabbitmq 15672      # management UI: http://localhost:15672 (user drivehub)
open http://localhost/api/v1/notifications/dev/inbox      # what notification-service delivered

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
| Restarts, `Killing ... failed liveness probe` | The app takes longer to start than the liveness probe allows (Grafana did, in Phase 4) | add a `startupProbe` or relax the liveness probe; check whether each restart redoes slow work |
| HPA shows `cpu: <unknown>` | metrics-server missing/not ready, or the container has no CPU request | `kubectl top pods`; `requests.cpu` in the Deployment |

## What we verified (Phase 2)

- Pod Security `restricted`: all pods (including MySQL, started directly as UID 999) are accepted.
- Rolling restart of the only backend pod under continuous traffic: **305/305 requests OK**.
- `kubectl delete pod mysql-0`: recreated with the same name and disk; data intact (40 students);
  ~10 s of API errors during the outage; backend **not** restarted (liveness doesn't check the DB, by design).
- `/actuator/**` is not reachable from outside; Swagger UI is, at http://localhost/swagger-ui.html.

## What we verified (Phase 3 and 4)

See the table in [../docs/phase3-design.md](../docs/phase3-design.md#7-verified-on-the-kind-cluster): consumer down,
broker down, database isolation, and the rollback toggle. Phase 4: all scrape targets up; `SmsDeliveryStuck`
fired about 4.5 min after RabbitMQ stopped and cleared after it returned; the HPA went from 2 to 5 frontend
pods within 30 s under load; with the rate-limit fix, 100 simulated visitors got 760/760 pages while one
visitor sending the same volume was limited after 200 pages.

## Exercises (try these yourself)

1. **Scale and spread.** `kubectl -n drivehub scale deployment/backend --replicas=2`, then
   `get pods -o wide`. Which nodes? Then `docker stop drivehub-worker2` (a node "dies"): watch
   `kubectl get pods -o wide -w` for a few minutes. What happens, and how long does it take? `docker start drivehub-worker2` after.
2. **Make the spread a rule.** In `base/30-frontend.yaml` change `whenUnsatisfiable` to `DoNotSchedule`,
   and in `base/60-autoscaling.yaml` set `minReplicas: 3`. `SKIP_BUILD=1 k8s/up.sh`. Why is one pod `Pending`?
3. **Break it on purpose.** Set the backend's memory limit to `300Mi`, apply, and find the reason
   for the failure using only the debugging order above. Then put it back.
4. **Bad config, no outage.** In `overlays/local/kustomization.yaml` set the backend's `SPRING_PROFILES_ACTIVE`
   to `demo,nonexistent` and change `SPRING_DATASOURCE_USERNAME` in `base/config/backend.env` to `nobody`.
   `kubectl diff -k k8s/overlays/local` first: what will change? Apply. Does the old pod keep serving? Why?
   (Hint: `maxUnavailable: 0` and readiness.) Revert and apply.
5. **Desired state wins.** `kubectl -n drivehub scale deployment/notification-service --replicas=4`, then
   `kubectl diff -k k8s/overlays/local` and `SKIP_BUILD=1 k8s/up.sh`. How many replicas now, and why? Now try
   the same with `deployment/frontend`: who sets it back this time? (The autoscaler.)
6. **Poison message.** Port-forward the RabbitMQ UI, open exchange `drivehub.notifications`, and
   publish a message with routing key `sms.requested` and payload `hello`. Where does it end up? Why
   doesn't it block the messages behind it?
7. **Watch the outbox buffer.** Scale `statefulset/rabbitmq` to 0, sign in 3 times in the browser,
   then look at `notification_outbox` (status, `last_error`). Scale it back and watch the inbox page.
8. **Watch an alert fire.** Repeat exercise 7, but leave RabbitMQ down for 5 minutes with Grafana's
   *DriveHub overview* and Prometheus *Alerts* open. When does `SmsDeliveryStuck` go pending, then firing? Why the gap?
9. **Autoscaling.** `kubectl -n drivehub get hpa frontend -w` in one terminal; in another, load the home page:
   `seq 1 20000 | xargs -P 30 -I{} curl -s -o /dev/null http://localhost/`. How fast does it scale up, how
   fast down, and which setting decides each? Why do many requests fail? (They all come from one IP: your Mac.)
