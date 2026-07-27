#!/usr/bin/env bash
# Deploys the full Fraud Rule Engine stack to AWS EKS.
# Targets an existing EKS cluster with the AWS Load Balancer Controller pre-installed.
# PostgreSQL is provided by Amazon RDS (Multi-AZ); no in-cluster DB is deployed.
#
# Prerequisites: kubectl, helm, aws, openssl, keytool (JDK)
#
# Required environment variables (must be exported before running):
#   RDS_ENDPOINT           — RDS endpoint hostname (e.g. fraud-db.xxxxxxxx.eu-west-1.rds.amazonaws.com)
#   ACM_CERTIFICATE_ARN    — ARN of the ACM certificate for the ALB HTTPS listener
#   WAF_ACL_ARN            — ARN of the AWS WAF v2 Web ACL to attach to the ALB
#   POSTGRES_APP_PASSWORD  — Password for the 'frauduser' RDS user
#
# Usage: bash k8s/deploy.sh
set -euo pipefail

NAMESPACE=fraud-engine
CERTS_DIR=/tmp/kafka-k8s-certs
JKS_PASSWORD=kafka-k8s-secret
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

# ─── Required environment variable validation ────────────────────────────────

for var in RDS_ENDPOINT ACM_CERTIFICATE_ARN WAF_ACL_ARN POSTGRES_APP_PASSWORD; do
  if [[ -z "${!var:-}" ]]; then
    echo "ERROR: required environment variable '${var}' is not set" >&2
    exit 1
  fi
done

# ─── Prerequisites check ────────────────────────────────────────────────────

for cmd in kubectl helm aws openssl keytool envsubst; do
  if ! command -v "$cmd" &>/dev/null; then
    echo "ERROR: $cmd is required but not found" >&2
    exit 1
  fi
done

echo "==> Cluster: $(kubectl config current-context)"

# ─── Helm repos ─────────────────────────────────────────────────────────────

echo ""
echo "==> Adding Helm repos..."
helm repo add bitnami           https://charts.bitnami.com/bitnami          2>/dev/null || true
helm repo add hashicorp         https://helm.releases.hashicorp.com         2>/dev/null || true
helm repo add external-secrets  https://charts.external-secrets.io          2>/dev/null || true
helm repo update bitnami hashicorp external-secrets

# ─── Namespace ──────────────────────────────────────────────────────────────

echo ""
echo "==> Creating namespace '${NAMESPACE}'..."
kubectl apply -f "$SCRIPT_DIR/namespace.yaml"

# ─── Vault (dev mode) ───────────────────────────────────────────────────────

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
# Helper — all vault CLI invocations inside the pod share these env vars.
_vault() {
  kubectl exec vault-0 -n "${NAMESPACE}" -- \
    env VAULT_ADDR=http://127.0.0.1:8200 VAULT_TOKEN=fraud-engine-root-token \
    vault "$@"
}

REDIS_PASSWORD="${REDIS_PASSWORD:-redis-k8s-secret}"
KAFKA_FRAUD_PASSWORD="${KAFKA_FRAUD_PASSWORD:-fraud-service-secret}"
KAFKA_TXN_PASSWORD="${KAFKA_TXN_PASSWORD:-txn-service-secret}"
KAFKA_SCHEMA_REGISTRY_PASSWORD="${KAFKA_SCHEMA_REGISTRY_PASSWORD:-schema-registry-secret}"

# RDS manages the database superuser — only the application user password is stored in Vault.
_vault kv put secret/fraud-engine/postgres \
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
kubectl create secret generic vault-token \
  -n "${NAMESPACE}" \
  --from-literal=token=fraud-engine-root-token \
  --dry-run=client -o yaml | kubectl apply -f -

# ─── External Secrets Operator ──────────────────────────────────────────────

echo ""
echo "==> Installing External Secrets Operator..."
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
for es in fraud-service-secrets transaction-service-secrets schema-registry-secrets redis-credentials; do
  kubectl wait externalsecret/"${es}" \
    -n "${NAMESPACE}" --for=condition=Ready --timeout=60s
done
echo "  All secrets synced"

# ─── Kafka TLS certificates ──────────────────────────────────────────────────
# Generates a self-signed CA + broker cert with K8s service DNS SANs.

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

# Broker keystore (mounted into Kafka pod by StatefulSet)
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

# ─── Infrastructure ─────────────────────────────────────────────────────────

echo ""
echo "==> Installing Redis..."
helm upgrade --install redis bitnami/redis \
  -n "${NAMESPACE}" \
  --version 27.0.15 \
  -f "$SCRIPT_DIR/helm/redis-values.yaml" \
  --wait --timeout 3m

echo ""
echo "==> Deploying Kafka (apache/kafka — KRaft + SASL_SSL + SCRAM-SHA-512)..."
kubectl apply -f "$SCRIPT_DIR/kafka.yaml"
kubectl rollout restart statefulset/kafka -n "${NAMESPACE}"
echo "==> Waiting for Kafka StatefulSet to be ready..."
kubectl rollout status statefulset/kafka -n "${NAMESPACE}" --timeout=5m

# ─── Application manifests ──────────────────────────────────────────────────

echo ""
echo "==> Applying application manifests..."
# Substitute RDS_ENDPOINT into configmap.yaml at apply time.
RDS_ENDPOINT="${RDS_ENDPOINT}" envsubst '${RDS_ENDPOINT}' \
  < "$SCRIPT_DIR/configmap.yaml" | kubectl apply -f -
kubectl apply -f "$SCRIPT_DIR/jaeger.yaml"
kubectl apply -f "$SCRIPT_DIR/schema-registry.yaml"
kubectl apply -f "$SCRIPT_DIR/gateway-deployment.yaml"
kubectl apply -f "$SCRIPT_DIR/gateway-service.yaml"
kubectl apply -f "$SCRIPT_DIR/deployment.yaml"
kubectl apply -f "$SCRIPT_DIR/service.yaml"
kubectl apply -f "$SCRIPT_DIR/hpa.yaml"
kubectl apply -f "$SCRIPT_DIR/pdb.yaml"
kubectl apply -f "$SCRIPT_DIR/networkpolicy.yaml"
kubectl apply -f "$SCRIPT_DIR/transaction-service-deployment.yaml"
kubectl apply -f "$SCRIPT_DIR/monitoring.yaml"
# Substitute ACM certificate ARN and WAF ACL ARN into ingress.yaml at apply time.
ACM_CERTIFICATE_ARN="${ACM_CERTIFICATE_ARN}" WAF_ACL_ARN="${WAF_ACL_ARN}" \
  envsubst '${ACM_CERTIFICATE_ARN} ${WAF_ACL_ARN}' \
  < "$SCRIPT_DIR/ingress.yaml" | kubectl apply -f -

# ─── Rollout health ─────────────────────────────────────────────────────────

echo ""
echo "==> Waiting for api-gateway rollout..."
kubectl rollout status deployment/api-gateway -n "${NAMESPACE}" --timeout=3m

echo "==> Waiting for fraud-service rollout..."
kubectl rollout status deployment/fraud-service -n "${NAMESPACE}" --timeout=5m

echo "==> Waiting for transaction-service rollout..."
kubectl rollout status deployment/transaction-service -n "${NAMESPACE}" --timeout=3m

# ─── Summary ────────────────────────────────────────────────────────────────

ALB_HOSTNAME=$(kubectl get ingress fraud-service -n "${NAMESPACE}" \
  -o jsonpath='{.status.loadBalancer.ingress[0].hostname}' 2>/dev/null || echo "<pending>")

echo ""
echo "============================================================"
echo " Deployment complete"
echo "============================================================"
echo ""
kubectl get pods -n "${NAMESPACE}"
echo ""
echo "Traffic path: AWS ALB → api-gateway → fraud-service"
echo ""
echo "ALB hostname: ${ALB_HOSTNAME}"
echo "(Point your DNS CNAME to this hostname)"
echo ""
echo "Test via ALB (after DNS propagation):"
echo "  curl -s -H 'X-API-Key: \$API_KEY_RISK_MANAGEMENT' https://fraud-engine.example.com/api/v1/rules | jq"
echo ""
echo "Debug via port-forward directly to api-gateway (bypasses ALB, still through gateway):"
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
