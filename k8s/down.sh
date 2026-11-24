#!/usr/bin/env bash
# Deletes the local kind cluster: every node container, pod and volume, INCLUDING the MySQL data.
# k8s/up.sh recreates everything (with fresh demo data).
#
# To remove only the app but keep the cluster and Traefik:  kubectl delete namespace drivehub
# (that also deletes the MySQL PersistentVolumeClaim, so the data too).
set -euo pipefail
kind delete cluster --name drivehub
