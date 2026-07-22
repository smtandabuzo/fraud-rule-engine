#!/usr/bin/env bash
# Removes the entire fraud-engine deployment from the cluster.
# Deleting the namespace removes all resources within it.
set -euo pipefail

NAMESPACE=fraud-engine

echo "==> Uninstalling Helm releases..."
helm uninstall external-secrets -n "${NAMESPACE}"  2>/dev/null || true
helm uninstall external-secrets -n external-secrets 2>/dev/null || true
helm uninstall vault            -n "${NAMESPACE}"  2>/dev/null || true
helm uninstall redis            -n "${NAMESPACE}"  2>/dev/null || true
helm uninstall postgres         -n "${NAMESPACE}"  2>/dev/null || true

echo "==> Removing cluster-scoped ESO webhook configurations..."
kubectl delete validatingwebhookconfiguration secretstore-validate    2>/dev/null || true
kubectl delete validatingwebhookconfiguration externalsecret-validate 2>/dev/null || true

echo "==> Deleting namespace '${NAMESPACE}'..."
kubectl delete namespace "${NAMESPACE}" --ignore-not-found

echo "==> Done"
