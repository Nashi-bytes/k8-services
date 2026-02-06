# Multi-stage build for optimized Docker image

# Stage 1: Build the application
FROM maven:3.9.6-eclipse-temurin-17 AS build
WORKDIR /app

COPY pom.xml .
RUN mvn dependency:go-offline -B

COPY src ./src
RUN mvn clean package -DskipTests

# Stage 2: Runtime image
FROM eclipse-temurin:17-jre-alpine
WORKDIR /app

# ✅ Create non-root user with NUMERIC UID (CRITICAL)
RUN addgroup -S appgroup -g 1001 \
 && adduser -S appuser -G appgroup -u 1001

# Copy the jar
COPY --from=build /app/target/*.jar app.jar

# Ensure permissions match numeric UID
RUN chown -R 1001:1001 /app

# 🔑 MUST be numeric for Kubernetes runAsNonRoot
USER 1001

EXPOSE 8080

# (Optional) Container-native healthcheck — Kubernetes probes still apply
HEALTHCHECK --interval=30s --timeout=3s --start-period=40s --retries=3 \
  CMD wget --no-verbose --tries=1 --spider http://localhost:8080/actuator/health || exit 1

# Optimized JVM settings for lower memory and thread usage
ENTRYPOINT ["java", \
  "-XX:+UseContainerSupport", \
  "-XX:MaxRAMPercentage=75.0", \
  "-XX:InitialRAMPercentage=50.0", \
  "-XX:+UseG1GC", \
  "-XX:MaxGCPauseMillis=100", \
  "-XX:+UseStringDeduplication", \
  "-Djava.security.egd=file:/dev/./urandom", \
  "-jar", "app.jar"]
