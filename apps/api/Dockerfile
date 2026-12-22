# Multi-stage build: compile the jar with Maven, then run it on a slim JRE.
FROM maven:3.9-eclipse-temurin-25 AS build
WORKDIR /build

# Cache dependencies in their own layer so source changes don't invalidate them.
COPY pom.xml .
RUN mvn -B -q dependency:go-offline

COPY src ./src
RUN mvn -B -q -DskipTests package

# -------------------------------------------------------------------
FROM eclipse-temurin:25-jre
WORKDIR /app

# Security patches published after the base image; pebble (unused, the entrypoint is java) is dropped.
RUN apt-get update && apt-get upgrade -y && rm -rf /var/lib/apt/lists/* /usr/bin/pebble

COPY --from=build /build/target/jimi-api.jar app.jar

EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
