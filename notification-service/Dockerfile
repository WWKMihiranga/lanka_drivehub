# syntax=docker/dockerfile:1
#
# notification-service image. Same recipe as backend/Dockerfile (see the comments there). Multi-stage:
#   1. build   - full JDK + Maven, compiles the jar and splits it into layers
#   2. runtime - JRE only, copies the layers; no compiler, no Maven, no source code
#
# Build:  docker build -t drivehub/notification-service:0.1.0 .
# Tests are not run here (they need Docker themselves, via Testcontainers): run ./mvnw verify first.

############################ 1. build ############################
FROM eclipse-temurin:21-jdk AS build
WORKDIR /workspace

# Copy only the build definition first. As long as pom.xml doesn't change, Docker reuses
# the cached "download dependencies" layer below, even when every .java file changed.
COPY mvnw pom.xml ./
COPY .mvn .mvn
# --mount=type=cache keeps ~/.m2 on the build machine between builds (it never ends up in the image).
RUN --mount=type=cache,target=/root/.m2 ./mvnw -B -q dependency:go-offline

COPY src src
# Package, then split the fat jar into layers, least to most frequently changing:
# dependencies / spring-boot-loader / snapshot-dependencies / application (our classes)
RUN --mount=type=cache,target=/root/.m2 ./mvnw -B -q package -DskipTests \
 && cp target/*.jar application.jar \
 && java -Djarmode=tools -jar application.jar extract --layers --destination extracted

############################ 2. runtime ############################
FROM eclipse-temurin:21-jre AS runtime

# Never run as root. A numeric UID lets Kubernetes verify it (runAsNonRoot) in Phase 2.
RUN groupadd --system --gid 10001 app \
 && useradd --system --uid 10001 --gid app --no-create-home --shell /usr/sbin/nologin app

WORKDIR /app
# One COPY per layer: a code-only change rebuilds and pushes just the small "application" layer
# (a few hundred KB), not the ~100 MB of libraries below it.
COPY --from=build /workspace/extracted/dependencies/ ./
COPY --from=build /workspace/extracted/spring-boot-loader/ ./
COPY --from=build /workspace/extracted/snapshot-dependencies/ ./
COPY --from=build /workspace/extracted/application/ ./

USER 10001
EXPOSE 8080

# JVM sizing comes from the container's memory limit, not the host's RAM:
#   MaxRAMPercentage=75 -> heap = 75% of the limit (the rest: metaspace, threads, buffers).
# UTC matches the pom / DrivehubApiApplication#useUtc; business time is Asia/Colombo in the app.
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError -Duser.timezone=UTC"

# Exec form (JSON array): java is PID 1 and receives SIGTERM directly -> graceful shutdown works.
ENTRYPOINT ["java", "-jar", "application.jar"]
