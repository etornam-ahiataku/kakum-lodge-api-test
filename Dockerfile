# The test suite, with every dependency and the Allure report tool already inside.
FROM node:24-bookworm-slim AS allure
RUN npm install --global --no-fund --no-audit allure@3.33.0

FROM maven:3.10.3-eclipse-temurin-21-noble
COPY --from=allure /usr/local/bin/node /usr/local/bin/node
COPY --from=allure /usr/local/lib/node_modules/allure /usr/local/lib/node_modules/allure
RUN ln -s /usr/local/lib/node_modules/allure/cli.js /usr/local/bin/allure

WORKDIR /suite
COPY pom.xml .
RUN mvn -B -q -ntp dependency:resolve
COPY src ./src
# Compiles the tests and downloads the test runner without running anything, so runs work offline.
RUN mvn -B -q -ntp test -Dgroups=none && rm -rf target/surefire-reports target/allure-results
COPY docker ./docker

ENV API_BASE_URL=http://localhost:8080
VOLUME /output
ENTRYPOINT ["bash", "docker/run-tests.sh"]
