# --- Build stage ---
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /app
COPY pom.xml .
# Retry + longer timeouts: protects against network blips truncating large
# downloads (a known issue with Docker Desktop's WSL2 networking on Windows).
# If a download fails partway through, Maven retries instead of failing the
# whole build immediately.
RUN mvn dependency:go-offline -B \
    -Dmaven.wagon.http.retryHandler.count=5 \
    -Dmaven.wagon.httpconnectionManager.ttlSeconds=120 \
    -Dmaven.wagon.http.pool=false \
    -Dhttp.connectionTimeout=60000 \
    -Dhttp.readTimeout=60000
COPY src ./src
RUN mvn clean package -DskipTests

# --- Run stage ---
FROM eclipse-temurin:17-jre-alpine
WORKDIR /app
COPY --from=build /app/target/*.jar app.jar
EXPOSE 8082
ENTRYPOINT ["java", "-jar", "app.jar"]
