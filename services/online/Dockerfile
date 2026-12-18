# The Skate online service (docs/online-service.md). Built by Render from this folder alone (render.yaml:
# dockerContext ./services/online), so it needs neither the engine nor its natives.
FROM gradle:8.14-jdk17 AS build
WORKDIR /src
COPY --chown=gradle:gradle . .
RUN gradle --no-daemon --console=plain installDist

FROM eclipse-temurin:17-jre
RUN useradd --system --no-create-home online
WORKDIR /app
COPY --from=build /src/build/install/online /app
USER online
# Render sets PORT; 8080 is the local default. The heap limit (-Xmx320m) is in the start script.
EXPOSE 8080
CMD ["/app/bin/online"]
