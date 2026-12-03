# Fraud Rule Engine — AWS production reference architecture

**Status: PROPOSED TARGET ONLY.** No AWS account resources, EKS cluster, financial network or production traffic have been deployed or verified for this design. This architecture describes what a production deployment *would require*; it does not upgrade the synthetic ATM lab to an actual payment switch.

**Version:** 25 November 2026. **Related:** [Current deployment lab](../DEPLOYMENT.md), [system design](../DESIGN.md), [ADR-006 hybrid demonstration-hosting decision](../ADR-006-hybrid-low-cost-hosting.md), [Spec 17 existing IaC readiness audit](../specs/17-aws-kubernetes-readiness-audit.md).

## 1. Scope and quality attributes

The product provides rule-based fraud decisions, durable evidence, Kafka event propagation, and restricted operations access. The synthetic ISO ATM flow is a demonstration boundary and would require regulated switch/device interfaces, certified processing, issuer/settlement contracts and explicit reconciliation before any production financial use.

**Objectives to agree before sizing:** authorised user/client populations; per-route traffic profile and peak burst; p95/p99 SLO under realistic concurrency; fraud decision availability, RPO/RTO, data-retention and audit requirements; jurisdiction and data locality; security/regulatory constraints; operating budget and support model. No unmeasured TPS, cost, or availability percentage is promised.

## 2. Logical AWS deployment

![Technology-aware proposed AWS architecture, explicitly not deployed](aws-reference-technology-map.svg)

The technology-aware reference includes embedded Amazon API Gateway, AWS Elastic Load Balancing, Spring Boot, React, PostgreSQL, Redis, Kafka and OpenTelemetry symbols. It is **proposed only** and is complemented by a more detailed, technology-icon topology below; no managed AWS services are deployed.


### Detailed proposed service topology — technology icons

![Proposed AWS service topology showing Amazon API Gateway, ALB, Spring Cloud Gateway, Spring Boot, React, PostgreSQL, Redis, Kafka and OpenTelemetry technology icons; AWS environment is not deployed](aws-proposed-detailed-technology-topology.svg)

[View full-size technology topology](aws-proposed-detailed-technology-topology.svg) · [Icon sources and attribution](architecture-icon-sources.md)

The first figure provides the high-level proposal; this second figure shows the **hypothetical** public edge, private integration, application services, data and governance components. Both are architecture illustrations rather than evidence of a running AWS deployment. For actual implementation details and responsibility boundaries, use the sections below.


**Networking:** Separate AWS accounts/environments; managed API Gateway terminates the external API edge; a VPC Link connects to an **internal ALB** and private application/data subnets spanning at least two Availability Zones, with tight security groups, restricted outbound traffic and VPC endpoints where practical. No public RDS/Redis/MSK listeners. Use a managed certificate and an agreed TLS termination and internal encryption strategy. Prefer no NAT dependency for services reachable via private endpoints where supported; calculate actual NAT/egress costs.

**Ingress:** Amazon API Gateway is the **proposed** internet-facing API entry point, with an HTTP API + VPC Link to an internal ALB as a starting design. A REST API may instead be required for native AWS WAF association, API-key usage plans, per-client throttling or richer request validation. The internal **Spring Cloud Gateway** remains in the initial migration path until its routing and resilience policies have been safely reassigned. React static assets may use a distinct CloudFront origin protected by AWS WAF; OIDC browser sessions terminate at the authenticated BFF and must not be mistaken for bearer JWTs. Do not expose synthetic TCP port 19090 or direct fraud-service ports externally.

**Identity:** Human operators authenticate with a production-grade OIDC provider and independent maker/checker identities; machine clients use revocable and scoped credentials. Prefer EKS Pod Identity or IRSA for AWS calls; Secrets Manager for long-lived non-IAM secrets. Never use Vault dev mode, fixed root tokens, static Redis passwords or plaintext environment files in the production path.

**Data boundaries:** PostgreSQL persists evaluations, outbox records, immutable/append-only audit evidence and domain state with migration governance; separate logical or physical stores for core evaluation and payment-demo lifecycle depending on isolation objectives. Size RDS Multi-AZ with validated storage, backups, failover and PITR; test restoration. Redis is non-authoritative cache/rate-limit state, never source of policy truth. Use private, encrypted cache endpoints with authentication and evaluated fail-closed behaviour.

**Event delivery:** Transactional outbox preserves DB atomicity, publishes at least once to MSK and requires per-consumer deduplication. Define partition key ordering for transactions/reversals, schema registry and compatibility checks, producer retries and bounded backoff, consumer lag/DLQ strategy, replay and poison-message handling. Exactly-once end-to-end payment processing is **not** implied by Kafka.

**Observability:** OpenTelemetry propagation for gateway→service→outbox/consumer traceability, low-cardinality Prometheus/Micrometer measurements, structured masked logs, dashboards and alarms for p95/p99, errors, CPU, JVM/GC, connection pools, Redis latency, Kafka lag, outbox age and circuit-breaker states. Prevent raw card/customer/credential values in telemetry.

### Infrastructure management — Terraform remote state and locking (proposed)

![Terraform infrastructure management boundary with Terraform, Amazon S3 and Amazon DynamoDB technology icons](aws-terraform-state-management-boundary.svg)

[View full-size infrastructure management diagram](aws-terraform-state-management-boundary.svg) · [Terraform backend example](../../terraform/backend.tf.example) · [Icon provenance](architecture-icon-sources.md)

This **separate infrastructure management/control-plane boundary** describes the proposed Terraform backend; it is **not** an application runtime data flow or evidence of provisioned AWS resources. An authorised engineer or CI runner invokes Terraform to reconcile AWS services through AWS APIs. Terraform **reads and writes state** to an S3 bucket and uses a DynamoDB table for **exclusive state locking** before changes. Spring Boot services, Kafka consumers and the synthetic ATM flow do **not** access the state backend.

| Control-plane concern | Documented backend setting | Purpose |
| --- | --- | --- |
| State store | S3 bucket `fraud-engine-tfstate` in `eu-west-1` | Durable shared state instead of developer-local production state |
| State object | `fraud-engine/terraform.tfstate` | Terraform resource mappings, outputs and potentially sensitive metadata |
| State protection | `encrypt = true`; bootstrap guidance enables S3 versioning and SSE-KMS | Encryption at rest and recovery of previous object versions |
| Concurrency guard | DynamoDB `fraud-engine-tfstate-lock`, `LockID` partition key | Serialises concurrent `plan/apply` operations with state lock acquisition |
| Bootstrap and execution | `terraform/backend.tf.example` copied to `backend.tf` after bucket/table creation | Initialise remote backend before infrastructure changes |

**Configuration versus deployment:** The tracked backend is an **example** that must be bootstrapped and enabled; CI currently runs `terraform init -backend=false` for static validation, not remote state access. The repository does not demonstrate an existing AWS state bucket, lock table or applied production environment. DynamoDB locking is the **documented legacy configuration**, not a new recommendation: current S3 backends can use native S3 lockfiles (`use_lockfile = true`), and migrating that mechanism should be a separately reviewed IaC decision. Restrict state object and lock access through dedicated IAM roles, block public S3 access, and never publish state files or credentials in repository artifacts.

## 2.1 Gateway modernization gap — current vs proposed

| Concern | Current local implementation | Proposed AWS production responsibility |
| --- | --- | --- |
| Public API entry | **Spring Cloud Gateway** (Java, WebFlux, Resilience4j) in Docker Compose on localhost port 8080 | **Amazon API Gateway** manages the public API surface, custom domains, TLS, route authorization and stage-level throttling |
| Private service integration | Spring Gateway routes to fraud-service on the Compose network | API Gateway **HTTP API → VPC Link → internal ALB → private EKS workloads**; route first to Spring Gateway during transition |
| Authentication and authorization | API-key validation, service-side role and policy checks; separate OIDC BFF/Keycloak sessions | API Gateway JWT/Lambda authorizer **where applicable**, with downstream role, scope, maker–checker and service credential checks preserved |
| Routing, retry and fault isolation | Spring Gateway route definitions, Redis rate limiter and Resilience4j circuit breaker | Consolidate external route mapping and rate limits at API Gateway; **do not assume** its managed integration substitutes for Spring Resilience4j circuit breakers or application-level retry/idempotency |
| API management, perimeter controls | Development entry point and local telemetry; no managed AWS API perimeter | Managed stages, metrics, access logs and policies; choose **REST API** if native WAF association, usage plans, API keys or advanced validation are required; for HTTP API place AWS WAF on supported adjacent entry points and design an equivalent protection boundary |
| Cost and latency | Java gateway consumes compute and operational support | API Gateway request/VPC Link charges and managed-service limits vs one less Java hop if Spring Gateway is eventually retired; measure both designs |

**Decision:** adopt Amazon API Gateway for the **proposed AWS public API edge**, but do **not** assume immediate replacement of Spring Cloud Gateway. In **Phase A**, retain Spring Gateway privately behind VPC Link and an internal ALB to preserve proven Redis-backed rate limiting, route-level policies, circuit-breaker state and security behaviour. In **Phase B**, migrate and regression-test each concern; only remove Spring Gateway when authorization, resilience, error/status mapping, trace propagation, client identity, latency and test coverage are demonstrably equivalent. Preserve the BFF's session/CSRF/OIDC controls and the fraud service's final authorization rules in both phases.

**Architecture decision still required:** choose API Gateway **HTTP API** for leaner private integration, or **REST API** if native AWS WAF integration, usage plans/API keys and advanced policy features are essential. This is not a claim that AWS API Gateway is provisioned. It is also **not** a claim that a standard HTTP API can accept raw ISO 8583 TCP traffic; physical ATM/switch integration is a separate regulated boundary.

AWS references: [HTTP private integrations via VPC Link](https://docs.aws.amazon.com/apigateway/latest/developerguide/http-api-develop-integrations-private.html), [HTTP vs REST API features](https://docs.aws.amazon.com/apigateway/latest/developerguide/http-api-vs-rest.html) and [HTTP API JWT authorizers](https://docs.aws.amazon.com/apigateway/latest/developerguide/http-api-jwt-authorizer.html).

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
