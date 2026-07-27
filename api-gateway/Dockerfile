FROM maven:3.9-eclipse-temurin-25 AS build
WORKDIR /app

COPY docker/zscaler-root.crt /tmp/zscaler-root.crt
RUN keytool -importcert -noprompt -alias zscaler-root \
    -file /tmp/zscaler-root.crt \
    -keystore "$JAVA_HOME/lib/security/cacerts" \
    -storepass changeit

# Copy all module POMs first for Docker layer caching of dependency resolution.
# Only api-gateway source is needed — the gateway has no dependency on fraud-common.
COPY pom.xml .
COPY fraud-common/pom.xml fraud-common/
COPY fraud-service/pom.xml fraud-service/
COPY transaction-service/pom.xml transaction-service/
COPY api-gateway/pom.xml api-gateway/
RUN mvn dependency:go-offline -pl api-gateway -B

COPY api-gateway/src api-gateway/src
RUN mvn -pl api-gateway package -DskipTests -B

FROM eclipse-temurin:25-jre-alpine
COPY docker/zscaler-root.crt /tmp/zscaler-root.crt
RUN addgroup -S app && adduser -S app -G app && \
    keytool -importcert -noprompt -alias zscaler-root \
    -file /tmp/zscaler-root.crt \
    -keystore "$JAVA_HOME/lib/security/cacerts" \
    -storepass changeit
WORKDIR /app
COPY --from=build /app/api-gateway/target/*.jar app.jar
USER app
EXPOSE 8080
HEALTHCHECK --interval=30s --timeout=5s --start-period=45s --retries=3 \
    CMD wget -q -O- http://localhost:8080/actuator/health || exit 1
ENTRYPOINT ["java", "-jar", "app.jar"]
