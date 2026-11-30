FROM eclipse-temurin:25-jdk AS build
WORKDIR /src
COPY gradlew settings.gradle.kts ./
COPY gradle gradle
COPY apps/core apps/core
COPY packages/plans/plans.json packages/plans/plans.json
RUN ./gradlew :core:bootJar --no-daemon

FROM eclipse-temurin:25-jre
WORKDIR /app
COPY --from=build /src/apps/core/build/libs/*.jar build/app.jar
# AOT cache (JEP 483/514, ADR-0020): extract the boot jar (the cache needs plain jars on the class
# path), then run a training start that exits once the context has refreshed. There is no database at
# build time, so Flyway and the scheduler are off; LLM engines and telemetry are off by default. The
# training flags must match the runtime ones (fly.toml JAVA_TOOL_OPTIONS and the entrypoint below).
RUN java -Djarmode=tools -jar build/app.jar extract --destination core && rm -rf build \
 && java -XX:AOTCacheOutput=app.aot -XX:+UseSerialGC -Xss512k -XX:MaxRAMPercentage=75 \
      -Dspring.context.exit=onRefresh -Dspring.flyway.enabled=false \
      -Dgeomaster.scan.scheduler.enabled=false -jar core/app.jar
EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-XX:AOTCache=/app/app.aot", "-jar", "/app/core/app.jar"]
