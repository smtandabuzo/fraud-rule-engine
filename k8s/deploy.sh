#!/usr/bin/env bash
# Deploys the full Fraud Rule Engine stack to Rancher Desktop (k3s).
# Represents a production Rancher deployment with SASL_SSL Kafka and SCRAM-SHA-512 auth.
#
# Prerequisites: kubectl, helm, docker, openssl, keytool (JDK)
# Usage: bash k8s/deploy.sh
set -euo pipefail

NAMESPACE=fraud-engine
CERTS_DIR=/tmp/kafka-k8s-certs
JKS_PASSWORD=kafka-k8s-secret
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

# ─── Prerequisites check ────────────────────────────────────────────────────

for cmd in kubectl helm docker openssl keytool; do
  if ! command -v "$cmd" &>/dev/null; then
    echo "ERROR: $cmd is required but not found" >&2
    exit 1
  fi
done

echo "==> Cluster: $(kubectl config current-context)"

# ─── Bitnami Helm repo ──────────────────────────────────────────────────────

echo ""
echo "==> Adding Bitnami Helm repo..."
helm repo add bitnami https://charts.bitnami.com/bitnami 2>/dev/null || true
helm repo update bitnami --fail-on-repo-update-fail

# ─── Namespace ──────────────────────────────────────────────────────────────

echo ""
echo "==> Creating namespace '${NAMESPACE}'..."
kubectl apply -f "$SCRIPT_DIR/namespace.yaml"

# ─── TLS certificates ───────────────────────────────────────────────────────
# Generates a self-signed CA + broker cert with K8s service DNS SANs.
# In production Rancher: replace with cert-manager Certificate resource
# referencing your internal CA or Let's Encrypt ClusterIssuer.

echo ""
echo "==> Generating Kafka TLS certificates..."
rm -rf "$CERTS_DIR" && mkdir -p "$CERTS_DIR"

# Self-signed CA
openssl genrsa -out "$CERTS_DIR/ca.key" 4096 2>/dev/null
openssl req -x509 -new -nodes \
  -key "$CERTS_DIR/ca.key" \
  -sha256 -days 365 \
  -subj "/CN=fraud-engine-k8s-ca/O=FraudEngine" \
  -out "$CERTS_DIR/ca.crt" 2>/dev/null

# Broker key + CSR
openssl genrsa -out "$CERTS_DIR/broker.key" 2048 2>/dev/null
openssl req -new \
  -key "$CERTS_DIR/broker.key" \
  -subj "/CN=kafka.${NAMESPACE}.svc.cluster.local" \
  -out "$CERTS_DIR/broker.csr" 2>/dev/null

# SANs cover all the DNS names a Kafka client might resolve
cat > "$CERTS_DIR/broker-san.cnf" <<EOF
[v3_req]
subjectAltName = DNS:kafka.${NAMESPACE}.svc.cluster.local,DNS:kafka-headless.${NAMESPACE}.svc.cluster.local,DNS:kafka-0.kafka-headless.${NAMESPACE}.svc.cluster.local,DNS:localhost,IP:127.0.0.1
EOF

openssl x509 -req \
  -in "$CERTS_DIR/broker.csr" \
  -CA "$CERTS_DIR/ca.crt" \
  -CAkey "$CERTS_DIR/ca.key" \
  -CAcreateserial \
  -out "$CERTS_DIR/broker.crt" \
  -days 365 \
  -extfile "$CERTS_DIR/broker-san.cnf" \
  -extensions v3_req 2>/dev/null

# Broker PKCS12 → JKS keystore
openssl pkcs12 -export \
  -in "$CERTS_DIR/broker.crt" \
  -inkey "$CERTS_DIR/broker.key" \
  -chain -CAfile "$CERTS_DIR/ca.crt" \
  -name kafka \
  -passout "pass:${JKS_PASSWORD}" \
  -out "$CERTS_DIR/broker.p12" 2>/dev/null

keytool -importkeystore -noprompt \
  -srckeystore  "$CERTS_DIR/broker.p12" -srcstoretype  PKCS12 -srcstorepass  "${JKS_PASSWORD}" \
  -destkeystore "$CERTS_DIR/kafka.keystore.jks" -deststoretype JKS \
  -deststorepass "${JKS_PASSWORD}" -destkeypass "${JKS_PASSWORD}" 2>/dev/null

# Client truststore (CA cert only — what Spring Boot apps trust)
keytool -importcert -noprompt \
  -alias CARoot \
  -file "$CERTS_DIR/ca.crt" \
  -keystore "$CERTS_DIR/kafka.truststore.jks" \
  -storepass "${JKS_PASSWORD}" 2>/dev/null

echo "  Certificates generated in ${CERTS_DIR}"

# ─── Certificate secrets ────────────────────────────────────────────────────

echo ""
echo "==> Creating certificate secrets..."

# Broker keystore (mounted into Kafka pod by Bitnami chart)
kubectl create secret generic kafka-broker-certs \
  -n "${NAMESPACE}" \
  --from-file=kafka.keystore.jks="$CERTS_DIR/kafka.keystore.jks" \
  --from-file=kafka.truststore.jks="$CERTS_DIR/kafka.truststore.jks" \
  --dry-run=client -o yaml | kubectl apply -f -

# Client truststore (mounted into fraud-service and transaction-service pods)
kubectl create secret generic kafka-client-truststore \
  -n "${NAMESPACE}" \
  --from-file=kafka.truststore.jks="$CERTS_DIR/kafka.truststore.jks" \
  --dry-run=client -o yaml | kubectl apply -f -

# ─── Import images into containerd ──────────────────────────────────────────
# Rancher Desktop exposes nerdctl for the containerd backend.
# If using the dockerd backend, images are already shared — nerdctl will fail
# gracefully and k3s will pull from Docker's image store directly.

echo ""
echo "==> Importing application images into k3s containerd..."
if command -v nerdctl &>/dev/null; then
  docker save sebackend-fraud-service:latest       | nerdctl --namespace k8s.io load
  docker save sebackend-transaction-service:latest | nerdctl --namespace k8s.io load
  echo "  Images imported via nerdctl"
else
  echo "  nerdctl not found — assuming dockerd mode (images already visible to k3s)"
fi

# ─── Infrastructure Helm charts ─────────────────────────────────────────────

echo ""
echo "==> Installing PostgreSQL..."
helm upgrade --install postgres bitnami/postgresql \
  -n "${NAMESPACE}" \
  -f "$SCRIPT_DIR/helm/postgres-values.yaml" \
  --wait --timeout 5m

echo ""
echo "==> Installing Redis..."
helm upgrade --install redis bitnami/redis \
  -n "${NAMESPACE}" \
  -f "$SCRIPT_DIR/helm/redis-values.yaml" \
  --wait --timeout 3m

echo ""
echo "==> Installing Kafka (SASL_SSL + SCRAM-SHA-512)..."
helm upgrade --install kafka bitnami/kafka \
  -n "${NAMESPACE}" \
  -f "$SCRIPT_DIR/helm/kafka-values.yaml" \
  --wait --timeout 10m

# ─── Application manifests ──────────────────────────────────────────────────

echo ""
echo "==> Applying application manifests..."
kubectl apply -f "$SCRIPT_DIR/secret.yaml"
kubectl apply -f "$SCRIPT_DIR/configmap.yaml"
kubectl apply -f "$SCRIPT_DIR/deployment.yaml"
kubectl apply -f "$SCRIPT_DIR/service.yaml"
kubectl apply -f "$SCRIPT_DIR/hpa.yaml"
kubectl apply -f "$SCRIPT_DIR/networkpolicy.yaml"
kubectl apply -f "$SCRIPT_DIR/transaction-service-deployment.yaml"

# ─── Rollout health ─────────────────────────────────────────────────────────

echo ""
echo "==> Waiting for fraud-service rollout..."
kubectl rollout status deployment/fraud-service -n "${NAMESPACE}" --timeout=5m

echo "==> Waiting for transaction-service rollout..."
kubectl rollout status deployment/transaction-service -n "${NAMESPACE}" --timeout=3m

# ─── Summary ────────────────────────────────────────────────────────────────

echo ""
echo "============================================================"
echo " Deployment complete"
echo "============================================================"
echo ""
kubectl get pods -n "${NAMESPACE}"
echo ""
echo "Access fraud-service locally:"
echo "  kubectl port-forward svc/fraud-service 8080:80 -n ${NAMESPACE}"
echo ""
echo "Then test:"
echo "  curl -s -H 'X-API-Key: test-api-key-dev-001' http://localhost:8080/api/v1/rules | jq"
