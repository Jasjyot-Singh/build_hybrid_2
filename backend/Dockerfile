# Stage 1: Build Spring Boot JAR with Maven + Java 21
FROM maven:3.9-eclipse-temurin-21-alpine AS builder
WORKDIR /build

COPY pom.xml .
RUN mvn -B -q dependency:go-offline

COPY src ./src
RUN mvn -B -DskipTests package

# Stage 2: Lightweight Java 21 runtime
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app

RUN mkdir -p /app/data
COPY --from=builder /build/target/*.jar /app/app.jar

ENV PORT=8080
ENV MITRA_DB_PATH=/app/data/mitra_db
ENV JAVA_TOOL_OPTIONS="-Xmx384m -XX:+UseSerialGC"

EXPOSE 8080

HEALTHCHECK --interval=15s --timeout=5s --start-period=25s --retries=5 \
  CMD wget -qO- "http://127.0.0.1:${PORT}/api/v1/health" || exit 1

ENTRYPOINT ["sh", "-c", "exec java -Djava.security.egd=file:/dev/./urandom -jar /app/app.jar"]

