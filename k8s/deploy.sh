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
echo "==> Adding Helm repos..."
helm repo add bitnami           https://charts.bitnami.com/bitnami          2>/dev/null || true
helm repo add hashicorp         https://helm.releases.hashicorp.com         2>/dev/null || true
helm repo add external-secrets  https://charts.external-secrets.io          2>/dev/null || true
helm repo add ingress-nginx     https://kubernetes.github.io/ingress-nginx  2>/dev/null || true
helm repo update bitnami hashicorp external-secrets ingress-nginx

# ─── Namespace ──────────────────────────────────────────────────────────────

echo ""
echo "==> Creating namespace '${NAMESPACE}'..."
kubectl apply -f "$SCRIPT_DIR/namespace.yaml"

# ─── Vault (dev mode) ───────────────────────────────────────────────────────
# Production Rancher: replace with HA Vault + auto-unseal (AWS KMS / Azure Key Vault)
# and authenticate ESO via Kubernetes service-account auth, not a static token.

echo ""
echo "==> Installing Vault (dev mode)..."
helm upgrade --install vault hashicorp/vault \
  -n "${NAMESPACE}" \
  --version 0.29.1 \
  -f "$SCRIPT_DIR/helm/vault-values.yaml" \
  --wait --timeout 3m

echo ""
echo "==> Waiting for Vault container to be ready..."
kubectl wait pod/vault-0 -n "${NAMESPACE}" --for=condition=Ready --timeout=60s

echo ""
echo "==> Bootstrapping Vault with secrets..."
# PRODUCTION: this block must NOT exist in a production deploy script.
# Secrets should be written to Vault exactly once by an authorised operator
# using a break-glass procedure (or a GitOps pipeline with OIDC auth), never
# by an automated deploy script that has unrestricted write access.
# Here we write defaults with env-var overrides so the local demo is runnable
# without manual setup — in production, export real values from your secrets
# manager before deploying, or skip this block entirely if Vault is pre-seeded.

# Helper — all vault CLI invocations inside the pod share these env vars.
_vault() {
  kubectl exec vault-0 -n "${NAMESPACE}" -- \
    env VAULT_ADDR=http://127.0.0.1:8200 VAULT_TOKEN=fraud-engine-root-token \
    vault "$@"
}

# Override any of these by exporting the variable before running deploy.sh.
# PRODUCTION: source these from your secrets manager (Vault, AWS SM, etc.)
# rather than keeping defaults here.
POSTGRES_ROOT_PASSWORD="${POSTGRES_ROOT_PASSWORD:-fraudpass}"
POSTGRES_APP_PASSWORD="${POSTGRES_APP_PASSWORD:-fraudpass}"
REDIS_PASSWORD="${REDIS_PASSWORD:-redis-k8s-secret}"
KAFKA_FRAUD_PASSWORD="${KAFKA_FRAUD_PASSWORD:-fraud-service-secret}"
KAFKA_TXN_PASSWORD="${KAFKA_TXN_PASSWORD:-txn-service-secret}"
KAFKA_SCHEMA_REGISTRY_PASSWORD="${KAFKA_SCHEMA_REGISTRY_PASSWORD:-schema-registry-secret}"

_vault kv put secret/fraud-engine/postgres \
  postgres-password="${POSTGRES_ROOT_PASSWORD}" \
  app-password="${POSTGRES_APP_PASSWORD}"

_vault kv put secret/fraud-engine/kafka \
  fraud-service-password="${KAFKA_FRAUD_PASSWORD}" \
  txn-service-password="${KAFKA_TXN_PASSWORD}" \
  schema-registry-password="${KAFKA_SCHEMA_REGISTRY_PASSWORD}" \
  truststore-password="${JKS_PASSWORD}"

_vault kv put secret/fraud-engine/redis \
  password="${REDIS_PASSWORD}"

echo "  Secrets loaded into Vault"

echo ""
echo "==> Creating Vault token secret for ESO..."
# PRODUCTION: replace with Kubernetes auth (no long-lived token in a K8s Secret).
# See the auth block comment in secretstore.yaml for the exact config.
kubectl create secret generic vault-token \
  -n "${NAMESPACE}" \
  --from-literal=token=fraud-engine-root-token \
  --dry-run=client -o yaml | kubectl apply -f -

# ─── External Secrets Operator ──────────────────────────────────────────────

echo ""
echo "==> Installing External Secrets Operator..."
# Remove any cluster-scoped webhook resources left by a previous ESO install in a
# different namespace — these are global and block re-installation.
kubectl delete validatingwebhookconfiguration secretstore-validate    2>/dev/null || true
kubectl delete validatingwebhookconfiguration externalsecret-validate 2>/dev/null || true
helm uninstall external-secrets -n external-secrets 2>/dev/null || true
helm upgrade --install external-secrets external-secrets/external-secrets \
  -n "${NAMESPACE}" \
  --version 0.10.3 \
  -f "$SCRIPT_DIR/helm/eso-values.yaml" \
  --wait --timeout 3m

echo ""
echo "==> Applying SecretStore and ExternalSecrets..."
kubectl apply -f "$SCRIPT_DIR/secretstore.yaml"
kubectl apply -f "$SCRIPT_DIR/external-secrets.yaml"

echo "==> Waiting for secrets to sync from Vault..."
kubectl wait secretstore/vault-backend \
  -n "${NAMESPACE}" --for=condition=Ready --timeout=60s
for es in fraud-service-secrets transaction-service-secrets schema-registry-secrets postgres-credentials redis-credentials; do
  kubectl wait externalsecret/"${es}" \
    -n "${NAMESPACE}" --for=condition=Ready --timeout=60s
done
echo "  All secrets synced"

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
# Rancher Desktop has two backends:
#   containerd: k3s uses /run/k3s/containerd/containerd.sock — import required
#   dockerd:    k3s shares Docker's image store — no import needed

echo ""
echo "==> Checking image availability for k3s..."
K3S_SOCK=/run/k3s/containerd/containerd.sock

if [ -S "$K3S_SOCK" ] && command -v nerdctl &>/dev/null; then
  echo "  containerd backend detected — importing images..."
  docker save sebackend-api-gateway:latest         | nerdctl --namespace k8s.io load
  docker save sebackend-fraud-service:latest       | nerdctl --namespace k8s.io load
  docker save sebackend-transaction-service:latest | nerdctl --namespace k8s.io load
  echo "  Images imported"
else
  echo "  dockerd backend detected — images already visible to k3s"
fi

# ─── NGINX Ingress Controller ───────────────────────────────────────────────
# Rancher Desktop (k3s): Traefik is the default ingress, but we install NGINX
# for parity with production Rancher (RKE2), which ships rke2-ingress-nginx.
# On a real RKE2 cluster this block is a no-op — rke2-ingress-nginx is
# already running and the ingressClassName 'nginx' resolves to it automatically.

echo ""
echo "==> Installing NGINX Ingress Controller..."
helm upgrade --install ingress-nginx ingress-nginx/ingress-nginx \
  -n ingress-nginx --create-namespace \
  --version 4.11.3 \
  --set controller.service.type=NodePort \
  --set controller.service.nodePorts.http=30080 \
  --set controller.service.nodePorts.https=30443 \
  --wait --timeout 3m

# Label the ingress-nginx namespace so the NetworkPolicy namespaceSelector matches.
kubectl label namespace ingress-nginx kubernetes.io/metadata.name=ingress-nginx --overwrite

# ─── TLS secret for ingress ──────────────────────────────────────────────────
# Self-signed certificate for Rancher Desktop — add fraud-service.internal to
# /etc/hosts (127.0.0.1) to use the ingress URL locally.
# Production Rancher: provision via cert-manager Certificate resource referencing
# your internal CA ClusterIssuer or Let's Encrypt; delete this block.

echo ""
echo "==> Generating ingress TLS certificate (self-signed, Rancher Desktop only)..."
openssl req -x509 -nodes -days 365 -newkey rsa:2048 \
  -keyout /tmp/fraud-service-tls.key \
  -out    /tmp/fraud-service-tls.crt \
  -subj   "/CN=fraud-service.internal/O=FraudEngine" \
  -addext "subjectAltName=DNS:fraud-service.internal" 2>/dev/null

kubectl create secret tls fraud-service-tls \
  -n "${NAMESPACE}" \
  --cert=/tmp/fraud-service-tls.crt \
  --key=/tmp/fraud-service-tls.key \
  --dry-run=client -o yaml | kubectl apply -f -

# ─── Infrastructure Helm charts ─────────────────────────────────────────────

echo ""
echo "==> Installing PostgreSQL..."
helm upgrade --install postgres bitnami/postgresql \
  -n "${NAMESPACE}" \
  --version 18.8.0 \
  -f "$SCRIPT_DIR/helm/postgres-values.yaml" \
  --wait --timeout 5m

echo ""
echo "==> Installing Redis..."
helm upgrade --install redis bitnami/redis \
  -n "${NAMESPACE}" \
  --version 27.0.15 \
  -f "$SCRIPT_DIR/helm/redis-values.yaml" \
  --wait --timeout 3m

echo ""
echo "==> Deploying Kafka (apache/kafka — KRaft + SASL_SSL + SCRAM-SHA-512)..."
# Custom StatefulSet — apache/kafka:latest (official ASF image, free).
# Bitnami Kafka image gated behind Bitnami Secure Images subscription since Aug 2025.
# SCRAM credentials bootstrapped in init container via kafka-storage.sh --add-scram.
kubectl apply -f "$SCRIPT_DIR/kafka.yaml"
# Restart Kafka so it picks up the newly generated broker keystore.
# kubectl apply only re-applies spec changes; cert rotation requires an explicit restart.
kubectl rollout restart statefulset/kafka -n "${NAMESPACE}"
echo "==> Waiting for Kafka StatefulSet to be ready (init container bootstraps SCRAM on first run)..."
kubectl rollout status statefulset/kafka -n "${NAMESPACE}" --timeout=5m

# ─── Application manifests ──────────────────────────────────────────────────

echo ""
echo "==> Applying application manifests..."
# secret.yaml is superseded — fraud-service-secrets and transaction-service-secrets
# are now owned by ExternalSecret resources and synced from Vault above.
kubectl apply -f "$SCRIPT_DIR/configmap.yaml"
kubectl apply -f "$SCRIPT_DIR/jaeger.yaml"
kubectl apply -f "$SCRIPT_DIR/schema-registry.yaml"
# API gateway — must be deployed before fraud-service so NetworkPolicy is in place
kubectl apply -f "$SCRIPT_DIR/gateway-deployment.yaml"
kubectl apply -f "$SCRIPT_DIR/gateway-service.yaml"
kubectl apply -f "$SCRIPT_DIR/deployment.yaml"
kubectl apply -f "$SCRIPT_DIR/service.yaml"
kubectl apply -f "$SCRIPT_DIR/hpa.yaml"
kubectl apply -f "$SCRIPT_DIR/pdb.yaml"
kubectl apply -f "$SCRIPT_DIR/ingress.yaml"
kubectl apply -f "$SCRIPT_DIR/networkpolicy.yaml"
kubectl apply -f "$SCRIPT_DIR/transaction-service-deployment.yaml"
kubectl apply -f "$SCRIPT_DIR/monitoring.yaml"

# ─── Rollout health ─────────────────────────────────────────────────────────

echo ""
echo "==> Waiting for api-gateway rollout..."
kubectl rollout status deployment/api-gateway -n "${NAMESPACE}" --timeout=3m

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
echo "Traffic path: NGINX Ingress → API Gateway → fraud-service"
echo ""
echo "Access via NGINX Ingress (add to /etc/hosts: 127.0.0.1 fraud-service.internal):"
echo "  https://fraud-service.internal:30443/api/v1/rules"
echo ""
echo "Test via ingress (through gateway):"
echo "  curl -sk -H 'X-API-Key: \$API_KEY_RISK_MANAGEMENT' https://fraud-service.internal:30443/api/v1/rules | jq"
echo ""
echo "Debug via port-forward directly to api-gateway (bypasses NGINX, still through gateway):"
echo "  kubectl port-forward svc/api-gateway 8080:80 -n ${NAMESPACE}"
echo "  curl -s -H 'X-API-Key: \$API_KEY_RISK_MANAGEMENT' http://localhost:8080/api/v1/rules | jq"
echo ""
echo "View distributed traces in Jaeger UI:"
echo "  kubectl port-forward svc/jaeger 16686:16686 -n ${NAMESPACE}"
echo "  open http://localhost:16686"
echo ""
echo "View metrics in Grafana (admin / admin):"
echo "  kubectl port-forward svc/grafana 3000:3000 -n ${NAMESPACE}"
echo "  open http://localhost:3000"
echo ""
echo "Prometheus:"
echo "  kubectl port-forward svc/prometheus 9090:9090 -n ${NAMESPACE}"
echo "  open http://localhost:9090"
