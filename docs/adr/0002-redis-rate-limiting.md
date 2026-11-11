# ADR-0002: Use Redis-backed token bucket for API rate limiting

**Status:** Accepted  
**Date:** 2026-07-15

## Context

The API gateway must enforce per-client rate limits to protect `fraud-service` from request floods, whether accidental (runaway batch job) or deliberate. The gateway will run as multiple replicas in Kubernetes. A rate limiter that holds state in the local JVM heap cannot enforce a per-client limit accurately across replicas — each pod would allow the full quota independently, multiplying the effective limit by the replica count.

The in-memory Caffeine design had a known multi-replica limitation: "Needs Redis for multi-replica safety." This ADR addresses that gap by using Redis-backed rate limiting.

## Decision

Use **Spring Cloud Gateway's built-in Redis rate limiter** (`spring-cloud-gateway-starter` + `spring-boot-starter-data-redis`) configured as a token bucket. Rate is keyed by the resolved API key (`ApiKeyKeyResolver`), so each client has an independent quota regardless of which gateway pod receives the request. Default: 10 requests/second burst, 5 replenish rate — overridable per deployment via environment variables.

## Alternatives Considered

| Option | Reason rejected |
|---|---|
| Caffeine in-memory | Unsafe for multi-replica; replica count multiplies the effective limit |
| Bucket4j with Redis backend | More control over algorithm; adds a dependency not already in the gateway stack; Spring Cloud Gateway's built-in covers the use case |
| External API Gateway (Kong, AWS API Gateway) | Correct for a large microservices fleet; significant operational overhead for a two-service domain project |
| Per-pod rate limiting with coordination | Would require distributed consensus on quota; complexity not justified |

## Consequences

**Positive**
- Rate limit is enforced accurately across all gateway replicas; adding replicas does not weaken the limit.
- Redis is already required for the fraud-service velocity and duplicate detection rules, so no new infrastructure dependency is introduced.
- Spring Cloud Gateway handles the Redis Lua script atomicity; no custom locking code required.

**Negative**
- Redis becomes a synchronous dependency on the hot path — a Redis outage or high latency directly impacts gateway throughput.
- Mitigation: `api-gateway` wraps Redis via Resilience4j circuit breaker; on open, requests pass through (fail-open) to avoid a Redis failure cascading into a full outage.
