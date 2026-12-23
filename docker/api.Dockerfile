# Builds the API under test from its unmodified source.
# The source arrives as the read-only build context "api-src" (see docker-compose.yml).
FROM maven:3.10.3-eclipse-temurin-21-noble AS build
WORKDIR /app
COPY --from=api-src pom.xml .
COPY --from=api-src src ./src
RUN --mount=type=cache,target=/root/.m2 mvn -B -q -DskipTests package

FROM eclipse-temurin:21-jre-noble
RUN apt-get update && apt-get install -y --no-install-recommends curl && rm -rf /var/lib/apt/lists/*
WORKDIR /app
COPY --from=build /app/target/cabins-api-*.jar app.jar
USER nobody
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
