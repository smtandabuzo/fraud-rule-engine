# Technology diagram icon sources

The SVG used by [README → Architecture](../../README.md#architecture) embeds vector paths of existing technology marks. All icon artwork is stored directly in the self-contained [SVG](fraud-rule-engine-technology-architecture.svg), with no external image requests, scripts, fonts, or runtime dependencies.

| Mark | Source |
| --- | --- |
| Keycloak | [Simple Icons — Keycloak](https://github.com/simple-icons/simple-icons/blob/master/icons/keycloak.svg) |
| Spring / Spring Cloud Gateway / Spring Boot | [Devicon — Spring](https://github.com/devicons/devicon/blob/master/icons/spring/spring-original.svg) |
| React | [Devicon — React](https://github.com/devicons/devicon/blob/master/icons/react/react-original.svg) |
| Express | [Devicon — Express](https://github.com/devicons/devicon/blob/master/icons/express/express-original.svg) |
| Java | [Devicon — Java](https://github.com/devicons/devicon/blob/master/icons/java/java-original.svg) |
| PostgreSQL | [Devicon — PostgreSQL](https://github.com/devicons/devicon/blob/master/icons/postgresql/postgresql-original.svg) |
| Redis | [Devicon — Redis](https://github.com/devicons/devicon/blob/master/icons/redis/redis-original.svg) |
| Apache Kafka | [Devicon — Apache Kafka](https://github.com/devicons/devicon/blob/master/icons/apachekafka/apachekafka-original.svg) |
| OpenTelemetry | [Devicon — OpenTelemetry](https://github.com/devicons/devicon/blob/master/icons/opentelemetry/opentelemetry-original.svg) |
| Jaeger | [Devicon — Jaeger](https://github.com/devicons/devicon/blob/master/icons/jaegertracing/jaegertracing-original.svg) |
| Prometheus | [Devicon — Prometheus](https://github.com/devicons/devicon/blob/master/icons/prometheus/prometheus-original.svg) |
| Grafana | [Devicon — Grafana](https://github.com/devicons/devicon/blob/master/icons/grafana/grafana-original.svg) |

Generic REST client, ATM client and outbox glyphs are locally drawn placeholders because they represent **roles or design patterns**, not vendor technologies. The labels and arrows were authored for this repository.

See each upstream project's licensing and trademark guidance: [Devicon licence](https://github.com/devicons/devicon/blob/master/LICENSE), [Simple Icons licence](https://github.com/simple-icons/simple-icons/blob/master/LICENSE.md). Brand names and logos remain the property of their respective owners.

**Boundary:** this diagram shows the current local/application composition. Amazon API Gateway is a *proposed* production entry point and is not represented as an already running gateway. The [AWS production architecture](aws-production-reference.md#21-gateway-modernization-gap--current-vs-proposed) explains the planned migration.
