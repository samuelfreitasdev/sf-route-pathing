# syntax=docker/dockerfile:1
# Built from the repository root: see compose.yaml. Targets: app (the API) and maps (the graph builder).
FROM node:24-alpine AS web
WORKDIR /web
COPY web/package.json web/package-lock.json ./
RUN npm ci --no-audit --no-fund
COPY web ./
RUN npm run build

FROM eclipse-temurin:25-jdk-noble AS build
WORKDIR /src
COPY .editorconfig ./
COPY backend ./backend
# the web interface is served by the application itself
COPY --from=web /web/dist ./backend/services/route-app/src/main/resources/static
WORKDIR /src/backend
RUN --mount=type=cache,target=/root/.gradle \
    ./gradlew --no-daemon :services:route-app:bootJar :services:route-maps:installDist

FROM eclipse-temurin:25-jre-noble AS base
RUN apt-get update && apt-get install -y --no-install-recommends curl && rm -rf /var/lib/apt/lists/*
# the same user in both images, so the app can read what the builder wrote in the shared volume
RUN useradd --uid 10001 --no-create-home route && mkdir -p /data/maps /data/graphs /var/log/route && chown -R route /data /var/log/route

FROM base AS maps
RUN apt-get update && apt-get install -y --no-install-recommends osmium-tool && rm -rf /var/lib/apt/lists/*
COPY --from=build /src/backend/services/route-maps/build/install/route-maps /opt/route-maps
COPY --chmod=755 infra/maps/build-graph.sh /usr/local/bin/build-graph.sh
USER route
ENV JAVA_OPTS="-XX:MaxRAMPercentage=75"
ENTRYPOINT ["build-graph.sh"]

FROM base AS app
COPY --from=build /src/backend/services/route-app/build/libs/route-app-*.jar /app/app.jar
USER route
EXPOSE 8080 8081
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/app.jar"]
