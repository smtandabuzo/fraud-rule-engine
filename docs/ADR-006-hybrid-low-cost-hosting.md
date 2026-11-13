# ADR-006: Cost-optimised hybrid hosting

**Status:** Accepted as a future implementation direction (discussion/decision only).  
**Date:** 2026-11-13  
**Production target:** AWS EKS-based architecture.  
**Implementation status:** Not provisioned; no deployment or local environment changes.

## Context
The Fraud Rule Engine needs an affordable hosted demonstration and engineering environment that preserves cloud-native patterns and provides credible evidence for an assessor, without the ongoing expense of a full managed AWS production stack. The assessor must distinguish proposed design from verified implementation.

## Alternatives and trade-offs

| Option | Advantages | Disadvantages | Outcome |
| --- | --- | --- | --- |
| A. Open-source VPS only (K3s, PostgreSQL, Kafka, Redis) | Low recurring cost; strong operational learning; maximum control | Self-managed backups, security, patching, durability and disaster recovery; limited AWS exposure | Considered, not selected |
| B. AWS EC2 + K3s | Direct AWS networking/IAM/EBS experience; closer cloud infrastructure | Potentially higher compute/storage/network cost; still self-managed Kubernetes and databases | Considered, not selected |
| **C. Hybrid VPS + selective AWS services** | **Lower-cost application hosting; real AWS IAM/S3/Terraform practice; Kubernetes portability** | **Cross-provider networking, egress, credentials and backup operations; no inherent HA** | **Selected** |

## Proposed architecture (not implemented)
- One reasonably sized VPS running **K3s**, initially a single node, with Traefik ingress and TLS. **Single-node means no high availability**.
- Existing containerized Java services, API gateway and frontend deployed with Helm/Argo CD where practical.
- Self-managed PostgreSQL, Apache Kafka and Redis initially; stateful services may be outside K3s to simplify operations. Preserve standard application connection contracts.
- Selective AWS services, especially **S3 as a candidate for encrypted off-site backups**, with least-privilege IAM and Terraform-managed resources. AWS usage must be explicitly budgeted.
- Prometheus/Grafana metrics first; add log aggregation only if resources justify it. Use SOPS/age or an equivalent secure approach for GitOps secrets.
- Starting capacity hypothesis: **approximately 16 GB RAM**; final sizing requires load and resource measurements.

## AWS production alignment

| Low-cost environment | AWS production target | Migration contract |
| --- | --- | --- |
| K3s on VPS | Amazon EKS | OCI images, Kubernetes manifests, Helm values |
| Traefik | AWS ALB / ingress | Ingress configuration |
| PostgreSQL | RDS PostgreSQL Multi-AZ | JDBC, schema and transaction semantics |
| Apache Kafka | Amazon MSK | Avro, topic/key semantics and producer/consumer behaviour |
| Redis | ElastiCache | Cache protocol and TTL semantics |
| Off-site S3 backup | AWS S3-based retention | Encryption, IAM, lifecycle and tested restore |
| Argo CD | GitOps on EKS | Deployment conventions |
| Prometheus/Grafana | AWS-compatible monitoring | Metrics and alerts |

The mapping does **not** establish equivalent security, availability, performance or production readiness.

## Cost and risk validation before implementation
1. Compare actual VPS price, storage, IPv4, backup, VAT and exchange-rate exposure against AWS EC2/EKS alternatives.
2. Calculate S3 storage/request/retrieval and cross-provider egress costs; set AWS budgets and alerts.
3. Validate latency and provider region relative to South African users, plus data-residency and privacy constraints.
4. Test backup **restoration**, PostgreSQL durability, Kafka persistence and recovery after node failure.
5. Measure memory, CPU, disk and network usage under realistic load; right-size before purchase.
6. Define RPO/RTO, TLS, network access, patching, secret rotation, monitoring and incident procedures.
7. Document single-node blast radius, and distinguish demo-grade resilience from production multi-AZ design.

## Decision and implementation gate
**Option C is the agreed direction, not authorization to provision anything.** Before implementation, produce a priced bill of materials, architecture diagram, security/backup plan, operational trade-off summary and proposed monthly budget for approval. Complete core Spec 05 Kafka failure/recovery validation first.

## Evidence for assessors
- This ADR records the alternatives, rationale and accepted trade-offs.
- Future evidence should include Terraform/Helm/Argo CD code, deployment history, test and recovery results, cost measurements and an explicit comparison to the AWS production target.
- **Current status:** architecture decision documented; hosted implementation and operational results **not yet verified**.
