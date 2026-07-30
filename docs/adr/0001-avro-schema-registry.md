# ADR-0001: Use Apache Avro with Confluent Schema Registry for Kafka event serialization

**Status:** Accepted  
**Date:** 2026-07-14

## Context

`transaction-service` publishes `TransactionReceived` events; `fraud-service` publishes `FraudEvaluationCompleted` events. Both services are deployed independently. A schema-breaking change — renaming a field, changing `amount` from a decimal string to a number, dropping a required field — would cause silent deserialization failures or runtime exceptions at the consumer. With plain JSON, nothing enforces compatibility between producer and consumer versions during deployment.

The team operates Confluent Platform for Kafka. Schema Registry is available as part of that stack at no additional operational cost.

## Decision

Encode all Kafka events as **Apache Avro** with schemas registered in **Confluent Schema Registry** (port 8081) under `BACKWARD` compatibility mode. Schemas live as `.avsc` files in `fraud-common/src/main/avro/`; Maven Avro plugin generates typed Java classes at compile time. The Confluent wire format (magic byte + 4-byte schema ID + Avro binary) is used for all messages.

## Alternatives Considered

| Option | Reason rejected |
|---|---|
| Plain JSON | No schema enforcement; breaking changes only surface at runtime under production load |
| Protobuf | Binary efficiency similar to Avro; requires `proto3` toolchain not already in the team's Maven setup; less native Confluent integration |
| JSON Schema Registry | Schema enforcement without binary efficiency; still requires the registry operational model with less wire savings |

## Consequences

**Positive**
- Schema Registry rejects producer registration that would break existing consumers — compatibility is enforced at CI/deploy time, not at runtime.
- Avro binary is 3–10× smaller than equivalent JSON for financial event payloads.
- Typed generated classes mean compile-time errors if producer/consumer drift on field names or types.
- Consumer-driven contract tests (`FraudEvaluationCompletedContractTest`) verify the Avro builder pattern produces contract-compatible events.

**Negative**
- Schema Registry is a required dependency; local Compose and CI stacks must include it.
- Messages are unreadable in Kafka UI without configuring the Schema Registry URL (`http://schema-registry:8081`).
- The Confluent parent POM is behind a paid repository, requiring explicit Avro version pinning in `dependencyManagement` to resolve `${avro.version}` without Capitec JFrog authentication.
