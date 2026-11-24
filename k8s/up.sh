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
TAG=0.1.0                        # must match the image tags in k8s/app/*.yaml
GATEWAY_API_VERSION=v1.6.3       # Gateway API CRDs supported by the Traefik chart below
TRAEFIK_CHART_VERSION=42.4.2
MYSQL_IMAGE=mysql:8.4

step() { printf '\n\033[1m==> %s\033[0m\n' "$*"; }

[ -f .env ] || { echo "Missing .env: cp .env.example .env, then fill it in."; exit 1; }
docker info >/dev/null 2>&1 || { echo "Docker is not running: start Docker Desktop."; exit 1; }

step "1/6 Cluster '$CLUSTER'"
if kind get clusters 2>/dev/null | grep -qx "$CLUSTER"; then
  echo "exists"
else
  kind create cluster --config k8s/kind-config.yaml
fi
kubectl config use-context "kind-$CLUSTER" >/dev/null

step "2/6 Platform: Gateway API CRDs + Traefik"
kubectl apply --server-side -f "https://github.com/kubernetes-sigs/gateway-api/releases/download/$GATEWAY_API_VERSION/standard-install.yaml" >/dev/null
helm repo add traefik https://traefik.github.io/charts >/dev/null 2>&1 || true
helm repo update traefik >/dev/null
helm upgrade --install traefik traefik/traefik --version "$TRAEFIK_CHART_VERSION" \
  -n traefik --create-namespace -f k8s/platform/traefik-values.yaml --wait --timeout 10m >/dev/null
echo "traefik $(helm -n traefik list -o json | python3 -c 'import sys,json; print(json.load(sys.stdin)[0]["status"])')"

if [ "${SKIP_BUILD:-}" != "1" ]; then
  step "3/6 Images: build and load into the kind nodes"
  docker build -q -t "drivehub/backend:$TAG" backend
  docker build -q -t "drivehub/frontend:$TAG" frontend
  kind load docker-image "drivehub/backend:$TAG" "drivehub/frontend:$TAG" --name "$CLUSTER"
  # mysql:8.4 is a multi-platform image of which Docker Desktop only has one platform locally;
  # `kind load docker-image` then fails ("content digest ... not found"). Export just this platform instead.
  if ! docker exec "$CLUSTER-worker" crictl inspecti "docker.io/library/$MYSQL_IMAGE" >/dev/null 2>&1; then
    docker image inspect "$MYSQL_IMAGE" >/dev/null 2>&1 || docker pull "$MYSQL_IMAGE"
    arch=$(docker info --format '{{.Architecture}}'); case "$arch" in aarch64|arm64) arch=arm64 ;; *) arch=amd64 ;; esac
    tar=$(mktemp -t mysql-image).tar
    docker save --platform "linux/$arch" "$MYSQL_IMAGE" -o "$tar"
    kind load image-archive "$tar" --name "$CLUSTER"
    rm -f "$tar"
  fi
else
  step "3/6 Images: skipped (SKIP_BUILD=1)"
fi

step "4/6 Namespace + Secret (from .env)"
kubectl apply -f k8s/app/00-namespace.yaml
# --dry-run + apply = "create or update". The values never touch a file in the repo.
kubectl -n drivehub create secret generic drivehub-secrets --from-env-file=.env --dry-run=client -o yaml | kubectl apply -f -

step "5/6 MySQL"
kubectl apply -f k8s/app/10-mysql.yaml
kubectl -n drivehub rollout status statefulset/mysql --timeout=5m

step "6/6 Backend, frontend, routes"
kubectl apply -f k8s/app/20-backend.yaml -f k8s/app/30-frontend.yaml -f k8s/app/40-routes.yaml
if [ "${SKIP_BUILD:-}" != "1" ]; then
  # Same tag, new image content: the Deployment spec didn't change, so Kubernetes wouldn't replace
  # the pods by itself. A restart rolls them onto the freshly loaded image (zero downtime).
  kubectl -n drivehub rollout restart deployment/backend deployment/frontend
fi
kubectl -n drivehub rollout status deployment/backend --timeout=5m
kubectl -n drivehub rollout status deployment/frontend --timeout=3m

step "Done"
kubectl -n drivehub get pods -o wide
echo
echo "Open http://localhost  (API: http://localhost/api/v1/meta, docs: http://localhost/swagger-ui.html)"
