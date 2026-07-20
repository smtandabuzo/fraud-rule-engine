FROM maven:3.9-eclipse-temurin-25 AS build
WORKDIR /app

# Zscaler performs SSL inspection on all HTTPS traffic; import its root CA so
# Maven can reach Maven Central and other HTTPS repositories.
COPY docker/zscaler-root.crt /tmp/zscaler-root.crt
RUN keytool -importcert -noprompt -alias zscaler-root \
    -file /tmp/zscaler-root.crt \
    -keystore "$JAVA_HOME/lib/security/cacerts" \
    -storepass changeit

COPY pom.xml .
COPY fraud-common/pom.xml fraud-common/
COPY fraud-service/pom.xml fraud-service/
COPY transaction-service/pom.xml transaction-service/
RUN mvn dependency:go-offline -pl fraud-common,fraud-service -B

COPY fraud-common/src fraud-common/src
COPY fraud-service/src fraud-service/src
RUN mvn -pl fraud-common,fraud-service package -DskipTests -B

FROM eclipse-temurin:25-jre-alpine
COPY docker/zscaler-root.crt /tmp/zscaler-root.crt
RUN addgroup -S app && adduser -S app -G app && \
    keytool -importcert -noprompt -alias zscaler-root \
    -file /tmp/zscaler-root.crt \
    -keystore "$JAVA_HOME/lib/security/cacerts" \
    -storepass changeit
WORKDIR /app
COPY --from=build /app/fraud-service/target/*.jar app.jar
USER app
EXPOSE 8080
HEALTHCHECK --interval=30s --timeout=5s --start-period=60s --retries=3 \
    CMD wget -q -O- http://localhost:8080/actuator/health || exit 1
ENTRYPOINT ["java", "-jar", "app.jar"]
