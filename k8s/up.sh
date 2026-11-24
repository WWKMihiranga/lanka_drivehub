#!/usr/bin/env bash
# Creates or updates the whole local Kubernetes setup. Safe to re-run: every step is idempotent.
#
#   k8s/up.sh                # build images, load them into kind, apply everything
#   SKIP_BUILD=1 k8s/up.sh   # re-apply only (images already loaded)
#
# Each step is a command you can also run by hand: see k8s/README.md.
set -euo pipefail
cd "$(dirname "$0")/.."

CLUSTER=drivehub
OVERLAY=k8s/overlays/local
# Upstream images, loaded from this Mac instead of pulled by every node over a slow line.
UPSTREAM_IMAGES=(mysql:8.4 rabbitmq:4.2-management-alpine)
GATEWAY_API_VERSION=v1.6.3       # Gateway API CRDs supported by the Traefik chart below
TRAEFIK_CHART_VERSION=42.4.2
METRICS_SERVER_CHART_VERSION=3.14.0
MONITORING_CHART_VERSION=93.9.0

step() { printf '\n\033[1m==> %s\033[0m\n' "$*"; }

# Image tags have ONE source of truth: the overlay's `images:` list.
tag_of() {
  awk -v img="$1" '$0 ~ "name: "img"$" {found=1; next} found && /newTag:/ {print $2; exit}' "$OVERLAY/kustomization.yaml"
}
BACKEND_TAG=$(tag_of drivehub/backend)
FRONTEND_TAG=$(tag_of drivehub/frontend)
NOTIFICATION_TAG=$(tag_of drivehub/notification-service)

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
for key in MYSQL_PASSWORD MYSQL_ROOT_PASSWORD DRIVEHUB_JWT_SECRET DRIVEHUB_PII_KEY RABBITMQ_PASSWORD NOTIFICATIONS_DB_PASSWORD GRAFANA_ADMIN_PASSWORD; do
  grep -q "^$key=." .env || { echo "Missing $key in .env (see .env.example)."; exit 1; }
done
docker info >/dev/null 2>&1 || { echo "Docker is not running: start Docker Desktop."; exit 1; }
echo "image tags from $OVERLAY: backend=$BACKEND_TAG frontend=$FRONTEND_TAG notification-service=$NOTIFICATION_TAG"

step "1/6 Cluster '$CLUSTER'"
if kind get clusters 2>/dev/null | grep -qx "$CLUSTER"; then
  echo "exists"
else
  kind create cluster --config k8s/kind-config.yaml
fi
kubectl config use-context "kind-$CLUSTER" >/dev/null

step "2/6 Platform: Gateway API + Traefik, metrics-server, Prometheus + Grafana"
kubectl apply --server-side -f "https://github.com/kubernetes-sigs/gateway-api/releases/download/$GATEWAY_API_VERSION/standard-install.yaml" >/dev/null
for repo in "traefik https://traefik.github.io/charts" "metrics-server https://kubernetes-sigs.github.io/metrics-server/" \
            "prometheus-community https://prometheus-community.github.io/helm-charts"; do
  helm repo add $repo >/dev/null 2>&1 || true
done
helm repo update traefik metrics-server prometheus-community >/dev/null
helm upgrade --install traefik traefik/traefik --version "$TRAEFIK_CHART_VERSION" \
  -n traefik --create-namespace -f k8s/platform/traefik-values.yaml --wait --timeout 10m >/dev/null
helm upgrade --install metrics-server metrics-server/metrics-server --version "$METRICS_SERVER_CHART_VERSION" \
  -n kube-system -f k8s/platform/metrics-server-values.yaml --wait --timeout 10m >/dev/null
kubectl create namespace monitoring --dry-run=client -o yaml | kubectl apply -f - >/dev/null
kubectl -n monitoring create secret generic grafana-admin --from-literal=admin-user=admin \
  --from-literal=admin-password="$(grep '^GRAFANA_ADMIN_PASSWORD=' .env | cut -d= -f2-)" --dry-run=client -o yaml | kubectl apply -f - >/dev/null
helm upgrade --install monitoring prometheus-community/kube-prometheus-stack --version "$MONITORING_CHART_VERSION" \
  -n monitoring -f k8s/platform/monitoring-values.yaml --wait --timeout 25m >/dev/null
helm list -A --no-headers | awk '{printf "  %-15s %-12s %s\n", $1, $2, $8}'

if [ "${SKIP_BUILD:-}" != "1" ]; then
  step "3/6 Images: build and load into the kind nodes"
  docker build -q -t "drivehub/backend:$BACKEND_TAG" backend
  docker build -q -t "drivehub/frontend:$FRONTEND_TAG" frontend
  docker build -q -t "drivehub/notification-service:$NOTIFICATION_TAG" notification-service
  kind load docker-image "drivehub/backend:$BACKEND_TAG" "drivehub/frontend:$FRONTEND_TAG" \
    "drivehub/notification-service:$NOTIFICATION_TAG" --name "$CLUSTER"
  for image in "${UPSTREAM_IMAGES[@]}"; do load_upstream "$image"; done
else
  step "3/6 Images: skipped (SKIP_BUILD=1)"
fi

step "4/6 Secrets for Kustomize"
# Kustomize may only read files inside the overlay folder. Write one env file per Secret, each holding
# only its own keys from the root .env (git-ignored, owner-only). See the overlay's secretGenerator.
write_secret() {   # write_secret <file> <KEY>...
  local file="$OVERLAY/secrets/$1"; shift
  ( umask 077; : > "$file"; for key in "$@"; do grep "^$key=" .env >> "$file"; done )
  echo "  $file: $*"
}
mkdir -p "$OVERLAY/secrets"; chmod 700 "$OVERLAY/secrets"
rm -f "$OVERLAY/.env"   # Phase 4 first draft copied the whole .env here; no longer used
write_secret mysql.env MYSQL_PASSWORD MYSQL_ROOT_PASSWORD
write_secret rabbitmq.env RABBITMQ_PASSWORD
write_secret backend.env DRIVEHUB_JWT_SECRET DRIVEHUB_PII_KEY
write_secret notifications-db.env NOTIFICATIONS_DB_PASSWORD

step "5/6 Apply the app (kubectl apply -k $OVERLAY)"
# A Job's pod spec is immutable, and its secret reference changes whenever the secret's hash does:
# delete it so the apply re-creates and re-runs it (the SQL is idempotent).
kubectl -n drivehub delete job notifications-db-init --ignore-not-found >/dev/null 2>&1 || true
kubectl apply -k "$OVERLAY"

step "6/6 Waiting for rollouts"
kubectl -n drivehub rollout status statefulset/mysql --timeout=5m
kubectl -n drivehub wait --for=condition=complete job/notifications-db-init --timeout=3m
kubectl -n drivehub rollout status statefulset/rabbitmq --timeout=5m
for d in backend notification-service frontend; do
  kubectl -n drivehub rollout status "deployment/$d" --timeout=5m
done

step "Done"
kubectl -n drivehub get pods -o wide
cat <<EOF

App:      http://localhost   (API /api/v1/meta, docs /swagger-ui.html, SMS inbox /api/v1/notifications/dev/inbox)
Grafana:  kubectl -n monitoring port-forward svc/monitoring-grafana 3001:80    -> http://localhost:3001 (admin / GRAFANA_ADMIN_PASSWORD)
Prometheus: kubectl -n monitoring port-forward svc/monitoring-kube-prometheus-prometheus 9090 -> http://localhost:9090
EOF
