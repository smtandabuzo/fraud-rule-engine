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

## Focused README flow illustrations

The three following illustrations also embed their technology icons as local SVG vectors, without external images, scripts, or fonts:

- [Current vs proposed gateway](gateway-current-vs-aws.svg) — Spring (current Spring Cloud Gateway and fraud service) and the Amazon API Gateway / Elastic Load Balancing service icons for the **proposed** AWS transition.
- [Core evaluation flow](core-fraud-evaluation-flow.svg) — Spring, PostgreSQL, Kafka, React, and Express.
- [Synthetic ATM transaction flow](synthetic-atm-transaction-flow.svg) — Java, Spring, PostgreSQL, Express, and React.

The **Amazon API Gateway** and **Elastic Load Balancing** icons were sourced from the [AWS architecture icons collection](https://github.com/icacho-dev/aws-architecture-icons), which mirrors AWS's [Architecture Center icon set](https://aws.amazon.com/architecture/icons/). The icons are used only for the **proposed** AWS environment and not to imply existing deployment. Product branding is not an endorsement by AWS. Generic REST clients, ISO ATM endpoints, VPC Link and outbox/consumer concepts use purpose-drawn symbols instead of misattributed product logos.

For the AWS design and explicit Spring Gateway migration boundaries, see [Gateway modernization](aws-production-reference.md#21-gateway-modernization-gap--current-vs-proposed).


## Development approach lifecycle illustration

The [spec-driven development lifecycle diagram](spec-driven-development-lifecycle.svg), displayed directly in the [README Development approach](../../README.md#development-approach), embeds the following technology marks as local SVG vectors sourced from Simple Icons:

| Mark | Source |
| --- | --- |
| OpenJDK | [Simple Icons — OpenJDK](https://github.com/simple-icons/simple-icons/blob/develop/icons/openjdk.svg) |
| JUnit 5 | [Simple Icons — JUnit 5](https://github.com/simple-icons/simple-icons/blob/develop/icons/junit5.svg) |
| GitHub Actions | [Simple Icons — GitHub Actions](https://github.com/simple-icons/simple-icons/blob/develop/icons/githubactions.svg) |
| GitHub | [Simple Icons — GitHub](https://github.com/simple-icons/simple-icons/blob/develop/icons/github.svg) |

The requirements, specifications and test-case catalogue nodes use locally drawn generic glyphs because those nodes are processes, not technologies. The BrowserStack Test Management catalogue is represented as a **case-recording activity**, not an assertion that backend tests ran on BrowserStack. Icons are embedded, not remotely loaded, and trademark ownership remains with the respective projects.

## Verification layers illustration

[Testing verification layers](testing-verification-layers.svg) embeds JUnit 5, Vitest, Locust and GitHub Actions marks from [Simple Icons](https://github.com/simple-icons/simple-icons/tree/develop/icons), and Playwright and BrowserStack marks from [Devicon](https://github.com/devicons/devicon/tree/master/icons). All vectors are embedded locally. BrowserStack compatibility execution and case management are distinct nodes; the latter does not establish test execution. Existing upstream licensing and trademark guidance applies.

## Proposed AWS reference topology

The [detailed proposed AWS service topology](aws-proposed-detailed-technology-topology.svg), embedded in [AWS production reference](aws-production-reference.md#2-logical-aws-deployment), uses vector technology marks already present in the existing project architecture diagrams: Amazon API Gateway and Elastic Load Balancing from the AWS architecture icon set; Spring, React, PostgreSQL, Redis, Apache Kafka and OpenTelemetry from the Devicon sources linked above. The icons are embedded in the repository SVG; no external image network calls are required. VPC Link, user/client identity, CloudFront+WAF, transactional outbox, ECR, Secrets Manager and IAM are named architecture components whose generic placeholders are **not** presented as vendor logos. The diagram is a **proposal only**; nothing indicates AWS deployment or actual issuer integration.

## Proposed Terraform infrastructure management boundary

The [Terraform state management diagram](aws-terraform-state-management-boundary.svg), embedded in the [AWS production reference](aws-production-reference.md#infrastructure-management--terraform-remote-state-and-locking-proposed), includes a **Terraform vector mark** (HashiCorp Terraform, based on the public [Terraform brand](https://developer.hashicorp.com/terraform)) and purpose-drawn **AWS-category-styled Amazon S3 and Amazon DynamoDB symbols**. The latter are **illustrative category treatments rather than imported official AWS vector assets**; names and colours clarify the intended services without claiming trademark-perfect AWS artwork. Engineer/CI runner, AWS API and runtime boundary are generic symbols and labels. All shapes are embedded in the SVG, with no external requests. The S3+DynamoDB backend is **documented as proposed and not deployed**. HashiCorp and AWS trademarks belong to their respective owners.
