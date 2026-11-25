# Fraud Rule Engine — AWS production reference architecture

**Status: PROPOSED TARGET ONLY.** No AWS account resources, EKS cluster, financial network or production traffic have been deployed or verified for this design. This architecture describes what a production deployment *would require*; it does not upgrade the synthetic ATM lab to an actual payment switch.

**Version:** 25 November 2026. **Related:** [Current deployment lab](../DEPLOYMENT.md), [system design](../DESIGN.md), [ADR-006 hybrid demonstration-hosting decision](../ADR-006-hybrid-low-cost-hosting.md), [Spec 17 existing IaC readiness audit](../../specs/17-aws-kubernetes-readiness-audit.md).

## 1. Scope and quality attributes

The product provides rule-based fraud decisions, durable evidence, Kafka event propagation, and restricted operations access. The synthetic ISO ATM flow is a demonstration boundary and would require regulated switch/device interfaces, certified processing, issuer/settlement contracts and explicit reconciliation before any production financial use.

**Objectives to agree before sizing:** authorised user/client populations; per-route traffic profile and peak burst; p95/p99 SLO under realistic concurrency; fraud decision availability, RPO/RTO, data-retention and audit requirements; jurisdiction and data locality; security/regulatory constraints; operating budget and support model. No unmeasured TPS, cost, or availability percentage is promised.

## 2. Logical AWS deployment

```mermaid
flowchart TD
  U["Operations browser / trusted API client"] --> EDGE["Route 53 / TLS / WAF + ALB"]
  EDGE --> IN["Ingress / EKS API Gateway and authenticated BFF"]
  IN --> F["Fraud service / policy evaluator — EKS private pods"]
  IN --> UI["React static site — separate origin/control plane as justified"]
  ATM["Synthetic ATM adapter only — isolated lab"] --> IN
  F --> DB[("RDS PostgreSQL Multi-AZ")]
  F --> CACHE[("ElastiCache Redis compatible / secured")]
  F --> EVENTS["Transactional outbox publisher"]
  EVENTS --> MSK[("Amazon MSK — private brokers")]
  MSK --> CONSUMERS["Idempotent event consumers"]
  IN -. "OTLP" .-> OBS["Collector / CloudWatch / metrics, traces and alerts"]
  F -. "OTLP" .-> OBS
  CONSUMERS -. "OTLP" .-> OBS
  SECRETS["Secrets Manager + IAM workload identity"] -. "scoped secrets" .-> F
  SECRETS -. "scoped secrets" .-> IN
  CICD["GitHub CI → ECR digest → reviewed GitOps rollout"] --> IN
  CICD --> F
```

**Networking:** Separate AWS accounts/environments; VPC segmented into public ALB and private application/data subnets spanning at least two Availability Zones, with tight security groups, restricted outbound traffic and VPC endpoints where practical. No public RDS/Redis/MSK listeners. Use a managed certificate and an agreed TLS termination and internal encryption strategy. Prefer no NAT dependency for services reachable via private endpoints where supported; calculate actual NAT/egress costs.

**Ingress:** AWS WAF and ALB provide edge protections and TLS routing; the internal gateway enforces API authentication, authorization, bounded timeouts, request validation and rate-limiting. The React site and BFF should be deployed with explicit origin/cookie/CSRF controls; cloud CDN/static hosting may serve React assets separately. Do not expose a synthetic TCP 19090 listener externally.

**Identity:** Human operators authenticate with a production-grade OIDC provider and independent maker/checker identities; machine clients use revocable and scoped credentials. Prefer EKS Pod Identity or IRSA for AWS calls; Secrets Manager for long-lived non-IAM secrets. Never use Vault dev mode, fixed root tokens, static Redis passwords or plaintext environment files in the production path.

**Data boundaries:** PostgreSQL persists evaluations, outbox records, immutable/append-only audit evidence and domain state with migration governance; separate logical or physical stores for core evaluation and payment-demo lifecycle depending on isolation objectives. Size RDS Multi-AZ with validated storage, backups, failover and PITR; test restoration. Redis is non-authoritative cache/rate-limit state, never source of policy truth. Use private, encrypted cache endpoints with authentication and evaluated fail-closed behaviour.

**Event delivery:** Transactional outbox preserves DB atomicity, publishes at least once to MSK and requires per-consumer deduplication. Define partition key ordering for transactions/reversals, schema registry and compatibility checks, producer retries and bounded backoff, consumer lag/DLQ strategy, replay and poison-message handling. Exactly-once end-to-end payment processing is **not** implied by Kafka.

**Observability:** OpenTelemetry propagation for gateway→service→outbox/consumer traceability, low-cardinality Prometheus/Micrometer measurements, structured masked logs, dashboards and alarms for p95/p99, errors, CPU, JVM/GC, connection pools, Redis latency, Kafka lag, outbox age and circuit-breaker states. Prevent raw card/customer/credential values in telemetry.

## 3. Resilience and safe operations

| Failure or change | Intended control | Evidence needed before production |
| --- | --- | --- |
| EKS node / AZ disruption | Multi-AZ replica placement, probes, PodDisruptionBudgets, controlled HPA, safe rolling updates | Node drain, AZ simulation, readiness/liveness verification |
| PostgreSQL instance failure | RDS Multi-AZ failover, connection re-establishment, PITR/backup | Restore drill, measured RTO/RPO, reconciliation and uniqueness invariants |
| Redis unavailability | Bounded timeouts and explicit policy/rate-limit fallback; no silent risk bypass | Chaos tests showing fail-closed decisions where required |
| Kafka broker unavailability | Durable outbox, retry, deduplication, replay recovery and lag alarms | Restart/replay tests including stale-worker fencing and duplicates |
| External issuer/switch / simulated ATM adapter | Correlated timeouts, idempotent retry, explicit UNKNOWN outcome, authoritative reconciliation | Device/switch integration certification and reversal/dispense recovery tests |
| Deployment failure / rollback | ECR image digests, pinned dependency/Helm versions, progressive rollout, documented rollbacks | Signed provenance and rollback drill, migration compatibility |
| Security incident | Restricted IAM, security groups, audited maker–checker changes, secret rotation | Access review, detection/response and rotation exercises |

Do not scale fraud workers on CPU alone before establishing real latency saturation and DB connection-pressure characteristics. HPA replica counts are hypotheses until measured under realistic loads.

## 4. Reference deployment profiles and trade-offs

| Profile | Compute | Data + messaging | Use / trade-off |
| --- | --- | --- | --- |
| **A — managed multi-AZ reference** | EKS managed nodes or Auto Mode in multiple AZs | RDS Multi-AZ, managed MSK tier chosen by throughput, managed ElastiCache | Preferred target for high availability where requirements and budget justify it; costly baseline and more service integration |
| **B — cost-controlled AWS** | ECS/Fargate or small EKS footprint where a Kubernetes requirement is real | RDS PostgreSQL, managed cache by need, small-scale Kafka alternative only if event compatibility/resilience is proven | Smaller operational footprint; needs measured sizing and explicit durability/HA concessions |
| **C — hybrid demonstration hosting (ADR-006)** | K3s/VPS plus selected AWS capabilities | Self-managed PostgreSQL/Kafka/Redis and optionally S3 backups | Previously selected as **future low-cost demonstration option**, **not equivalent to AWS multi-AZ production** |

Cost estimates require a target AWS Region, instance sizes, storage/IOPS, AZ count, traffic/egress, MSK broker/serverless configuration, monitoring retention, support and backups; do not attach unverified monthly figures. Apply budgets, tagging and alarms before any provisioned test environment.

## 5. Implementation alignment and blockers

The repository already includes `terraform/main.tf`, EKS manifests under `k8s/`, Docker images and GitHub Actions workflows, but these are **source artifacts**, not verified AWS resources. Existing static audit identified:

1. `k8s/deploy.sh` boots **Vault dev mode with a fixed root token** — unacceptable for production.
2. Development default secrets and ad-hoc certificate generation, plus **Redis auth disabled** in current local Helm configuration.
3. Mutable local `:latest` deployment images instead of ECR digest-pinned release artifacts.
4. Destructive/side-effectful deployment bootstrap for ESO/webhooks/Kafka; no safe audited production rollout.
5. HPA, probes, network policy, least-privilege identity, storage and restore claims need real isolated-cluster tests.
6. Spec 15's isolated **10-user synthetic HTTP fraud-preflight gate PASSED** on [#45571686649](https://github.com/smtandabuzo/fraud-rule-engine/actions/runs/45571686649) (p95 110ms, p99 130ms, 0% failures); this does **not** validate AWS production capacity, high availability or end-to-end ISO ATM TPS. Prior #45403872519 failure remains historical.
7. Safely completing ISO reversal/dispense and authoritative outcome reconciliation requires additional implementation and verification; the synthetic demonstration must not be treated as a production bank interface.

Prioritize remediation and evidence, rather than deploying the current development bootstrap verbatim.

## 6. Staged verification roadmap

- **Stage 0 — design baseline:** approve traffic/SLO, RPO/RTO, threat model and regulatory boundaries; record a versioned component and data-flow inventory.
- **Stage 1 — safe IaC:** split dev from production overlays, replace secrets, pin ECR digests, validate Terraform/Kubernetes templates statically and enforce least-privilege network controls.
- **Stage 2 — disposable nonproduction AWS:** only after explicit cost/permission approval, provision isolated accounts/VPC, exercise ingress, identity, health and dependency failure/restore.
- **Stage 3 — performance and resilience:** benchmark the *actual target deployment*, test scaling/recovery and fix or explicitly reject any unmet latency/SLO. Keep Git SHA, configuration and artifact evidence.
- **Stage 4 — production review:** formally accept security, rollback, backup, DR, incident operations and payment integration constraints. No live regulated flow until certification and controls are demonstrated.

## 7. Reference guidance

- AWS Well-Architected — reliability pillar: https://docs.aws.amazon.com/wellarchitected/latest/reliability-pillar/
- AWS Financial Services Lens — reliability: https://docs.aws.amazon.com/wellarchitected/latest/financial-services-industry-lens/reliability.html
- AWS EKS reliability for applications: https://docs.aws.amazon.com/eks/latest/best-practices/application.html
- AWS EKS IAM and Pod Identity: https://docs.aws.amazon.com/eks/latest/best-practices/identity-and-access-management.html

These are design references, **not** attestations that the repository implements their guidance.
