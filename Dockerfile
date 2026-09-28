# Stage 1: Build application with Gradle
FROM eclipse-temurin:17-jdk-jammy AS builder
WORKDIR /workspace

# Mạng công ty chặn và giải mã TLS: nạp CA nội bộ (nếu có) để Gradle tải được.
# certs/ không có file .crt nào thì vòng lặp bỏ qua.
COPY certs/ /tmp/certs/
RUN for f in /tmp/certs/*.crt; do \
      [ -f "$f" ] || continue; \
      keytool -importcert -noprompt -cacerts -storepass changeit \
              -alias "$(basename "$f" .crt)" -file "$f"; \
    done

COPY gradlew .
COPY gradle gradle
COPY build.gradle.kts .
COPY settings.gradle.kts .

RUN ./gradlew dependencies --no-daemon || true

COPY src src
RUN ./gradlew bootJar --no-daemon -x test

# Stage 2: Minimal runtime
FROM eclipse-temurin:17-jre
WORKDIR /app

RUN apt-get update && apt-get install -y --no-install-recommends wget curl && rm -rf /var/lib/apt/lists/*

# Create dedicated non-root user and group (Fixes Trivy DS-0002)
RUN groupadd -g 10001 appgroup && \
    useradd -u 10001 -g appgroup -s /bin/sh -d /app appuser && \
    chown -R appuser:appgroup /app

COPY --from=builder --chown=appuser:appgroup /workspace/build/libs/report-service-0.0.1-SNAPSHOT.jar app.jar

USER appuser

EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
