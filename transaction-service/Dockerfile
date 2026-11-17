# Provides the Confluent Maven JARs without touching packages.confluent.io.
# The cp-schema-registry image ships kafka-avro-serializer and its Confluent
# transitive deps; using it as a source stage works on any machine where
# Docker Hub is reachable (Capitec or external).
FROM confluentinc/cp-schema-registry:7.8.0 AS confluent-jars

FROM maven:3.9-eclipse-temurin-25 AS build
WORKDIR /app

# Seed Confluent JARs into the local Maven repo from the schema-registry image.
# Generated POMs are minimal; the service POMs declare all Confluent artifacts
# explicitly so Maven puts every JAR on the compile classpath without needing
# transitive resolution through packages.confluent.io.
COPY --from=confluent-jars /usr/share/java/schema-registry /tmp/confluent-jars
RUN for artifact in kafka-avro-serializer kafka-schema-serializer \
                    kafka-schema-registry-client common-utils common-config; do \
      jar=$(find /tmp/confluent-jars -name "${artifact}-7.8.0.jar" 2>/dev/null | head -1); \
      if [ -n "$jar" ]; then \
        mvn install:install-file -q \
          -DgroupId=io.confluent -DartifactId="$artifact" \
          -Dversion=7.8.0 -Dpackaging=jar -DgeneratePom=true \
          -Dfile="$jar"; \
      fi; \
    done

COPY pom.xml .
COPY fraud-common/pom.xml fraud-common/
COPY transaction-service/pom.xml transaction-service/
COPY fraud-service/pom.xml fraud-service/
COPY api-gateway/pom.xml api-gateway/
# The root reactor lists this module even when this build selects another one.
COPY payment-integration-service/pom.xml payment-integration-service/
RUN mvn dependency:go-offline -pl fraud-common,transaction-service -B

COPY fraud-common/src fraud-common/src
COPY transaction-service/src transaction-service/src
RUN mvn -pl fraud-common,transaction-service package -DskipTests -B

FROM eclipse-temurin:25-jre-alpine
RUN addgroup -S app && adduser -S app -G app
WORKDIR /app
COPY --from=build /app/transaction-service/target/transaction-service-*-exec.jar app.jar
USER app
EXPOSE 8081
HEALTHCHECK --interval=30s --timeout=5s --start-period=60s --retries=3 \
    CMD wget -q -O- http://localhost:8081/actuator/health || exit 1
ENTRYPOINT ["java", "-jar", "app.jar"]
