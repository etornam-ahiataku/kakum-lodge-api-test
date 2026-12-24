# Builds the API under test from its unmodified source.
# The source arrives as the read-only build context "api-src" (see docker-compose.yml).
# The linter does not know such contexts, so its rule DL3022 is switched off for those two lines.
FROM maven:3.10.3-eclipse-temurin-21-noble AS build
WORKDIR /app
# hadolint ignore=DL3022
COPY --from=api-src pom.xml .
# hadolint ignore=DL3022
COPY --from=api-src src ./src
RUN --mount=type=cache,target=/root/.m2 mvn -B -q -DskipTests package

FROM eclipse-temurin:21-jre-noble
WORKDIR /app
COPY --from=build /app/target/cabins-api-*.jar app.jar
# "nobody": the API needs no special rights
USER 65534
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
