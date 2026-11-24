#!/usr/bin/env bash
# Creates or updates the whole local Kubernetes setup. Safe to re-run: every step is idempotent.
#
#   k8s/up.sh                # build images, load them into kind, apply everything
#   SKIP_BUILD=1 k8s/up.sh   # re-apply manifests only (images already loaded)
#
# Each step is a command you can also run by hand: see k8s/README.md.
set -euo pipefail
cd "$(dirname "$0")/.."

CLUSTER=drivehub
# Our images. Each tag must match the image: line in its k8s/app/*.yaml. New build of changed code -> new tag.
BACKEND_TAG=0.2.0
FRONTEND_TAG=0.1.0
NOTIFICATION_TAG=0.1.0
# Upstream images, loaded from this Mac instead of pulled by every node over a slow line.
UPSTREAM_IMAGES=(mysql:8.4 rabbitmq:4.2-management-alpine)
GATEWAY_API_VERSION=v1.6.3       # Gateway API CRDs supported by the Traefik chart below
TRAEFIK_CHART_VERSION=42.4.2

step() { printf '\n\033[1m==> %s\033[0m\n' "$*"; }

# `kind load docker-image` fails for multi-platform images Docker Desktop holds only one platform of
# ("content digest ... not found"). Export just this Mac's platform and load the archive instead.
load_upstream() {
  local image=$1 arch tar
  if docker exec "$CLUSTER-worker" crictl inspecti "docker.io/library/$image" >/dev/null 2>&1; then
    echo "$image already on the nodes"; return
  fi
  docker image inspect "$image" >/dev/null 2>&1 || docker pull "$image"
  arch=$(docker info --format '{{.Architecture}}'); case "$arch" in aarch64|arm64) arch=arm64 ;; *) arch=amd64 ;; esac
  tar=$(mktemp -t kind-image).tar
  docker save --platform "linux/$arch" "$image" -o "$tar"
  kind load image-archive "$tar" --name "$CLUSTER"
  rm -f "$tar"
}

[ -f .env ] || { echo "Missing .env: cp .env.example .env, then fill it in."; exit 1; }
for key in MYSQL_PASSWORD MYSQL_ROOT_PASSWORD DRIVEHUB_JWT_SECRET DRIVEHUB_PII_KEY RABBITMQ_PASSWORD NOTIFICATIONS_DB_PASSWORD; do
  grep -q "^$key=." .env || { echo "Missing $key in .env (see .env.example)."; exit 1; }
done
docker info >/dev/null 2>&1 || { echo "Docker is not running: start Docker Desktop."; exit 1; }

step "1/7 Cluster '$CLUSTER'"
if kind get clusters 2>/dev/null | grep -qx "$CLUSTER"; then
  echo "exists"
else
  kind create cluster --config k8s/kind-config.yaml
fi
kubectl config use-context "kind-$CLUSTER" >/dev/null

step "2/7 Platform: Gateway API CRDs + Traefik"
kubectl apply --server-side -f "https://github.com/kubernetes-sigs/gateway-api/releases/download/$GATEWAY_API_VERSION/standard-install.yaml" >/dev/null
helm repo add traefik https://traefik.github.io/charts >/dev/null 2>&1 || true
helm repo update traefik >/dev/null
helm upgrade --install traefik traefik/traefik --version "$TRAEFIK_CHART_VERSION" \
  -n traefik --create-namespace -f k8s/platform/traefik-values.yaml --wait --timeout 10m >/dev/null
echo "traefik $(helm -n traefik list -o json | python3 -c 'import sys,json; print(json.load(sys.stdin)[0]["status"])')"

if [ "${SKIP_BUILD:-}" != "1" ]; then
  step "3/7 Images: build and load into the kind nodes"
  docker build -q -t "drivehub/backend:$BACKEND_TAG" backend
  docker build -q -t "drivehub/frontend:$FRONTEND_TAG" frontend
  docker build -q -t "drivehub/notification-service:$NOTIFICATION_TAG" notification-service
  kind load docker-image "drivehub/backend:$BACKEND_TAG" "drivehub/frontend:$FRONTEND_TAG" \
    "drivehub/notification-service:$NOTIFICATION_TAG" --name "$CLUSTER"
  for image in "${UPSTREAM_IMAGES[@]}"; do load_upstream "$image"; done
else
  step "3/7 Images: skipped (SKIP_BUILD=1)"
fi

step "4/7 Namespace + Secret (from .env)"
kubectl apply -f k8s/app/00-namespace.yaml
# --dry-run + apply = "create or update". The values never touch a file in the repo.
kubectl -n drivehub create secret generic drivehub-secrets --from-env-file=.env --dry-run=client -o yaml | kubectl apply -f -

step "5/7 Data: MySQL, the notifications database, RabbitMQ"
kubectl apply -f k8s/app/10-mysql.yaml -f k8s/app/15-rabbitmq.yaml
kubectl -n drivehub rollout status statefulset/mysql --timeout=5m
# A Job's pod spec can't be changed in place: delete and re-create it so it runs again (the SQL is idempotent).
kubectl -n drivehub delete job notifications-db-init --ignore-not-found >/dev/null
kubectl apply -f k8s/app/25-notifications-db.yaml
kubectl -n drivehub wait --for=condition=complete job/notifications-db-init --timeout=3m
kubectl -n drivehub rollout status statefulset/rabbitmq --timeout=5m

step "6/7 Services: backend, notification-service, frontend, routes"
kubectl apply -f k8s/app/20-backend.yaml -f k8s/app/30-frontend.yaml -f k8s/app/35-notification-service.yaml -f k8s/app/40-routes.yaml
if [ "${SKIP_BUILD:-}" != "1" ]; then
  # A rebuilt image under an unchanged tag doesn't change the Deployment spec, so Kubernetes wouldn't
  # replace the pods by itself. A restart rolls them onto the freshly loaded image (zero downtime).
  kubectl -n drivehub rollout restart deployment/backend deployment/frontend deployment/notification-service
fi

step "7/7 Waiting for rollouts"
for d in backend notification-service frontend; do
  kubectl -n drivehub rollout status "deployment/$d" --timeout=5m
done

step "Done"
kubectl -n drivehub get pods -o wide
echo
echo "Open http://localhost  (API: /api/v1/meta, docs: /swagger-ui.html, SMS inbox: /api/v1/notifications/dev/inbox)"
