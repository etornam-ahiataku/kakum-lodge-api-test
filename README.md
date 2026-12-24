# Kakum Lodge API tests

Automated tests for the [Kakum Lodge booking API](https://github.com/etornam-ahiataku/spring-web-c-kakum-lodge).
They run on every push and pull request, and fail the build if a booking can be duplicated, an overlap can slip through, or an
endpoint stops keeping its contract.

| Document | What is in it |
|---|---|
| [TEST_STRATEGY.md](TEST_STRATEGY.md) | The test plan: scope, approach, endpoints, and 77 test cases, each linked to its automated test |
| [TEST_NOTE.md](TEST_NOTE.md) | Results, rationale, proof that the tests can fail, API findings, and gaps |
| [Report, all passing](docs/images/allure-all-passing.jpg) and [failure detail](docs/images/allure-failure-detail.jpg) | Screenshots of the Allure report. The full report is an artifact of every pipeline run |

## Run everything with Docker

Needs only Docker. The API's source must be in a folder next to this one, or set `API_SRC` to its path.

```powershell
docker compose up --build --exit-code-from tests
```

This builds and starts the API, runs the suite, and writes to `test-output/`:

* `allure-report/index.html`: the report, one file, opens in any browser
* `surefire-reports/` and `allure-results/`: raw results

The command exits with an error if any test fails. The report is written either way.

## Run the tests from Maven or an IDE

Needs JDK 21 and Maven. Start the API, then run the tests:

```powershell
docker compose up -d --build --wait api
```

```powershell
mvn test
```

Useful variations:

Only one feature or type, by tag (the full list is in the [test plan](TEST_STRATEGY.md#6-environment-and-tools)):

```powershell
mvn test "-Dgroups=retry-safety"
```

Against an API at another address:

```powershell
$env:API_BASE_URL = "http://localhost:9090"; mvn test
```

Build the Allure report from that run. The first time takes a few minutes, because it downloads the report tool:

```powershell
mvn allure:report
```

Stop the API again:

```powershell
docker compose down
```

## Postman

Import both files from [postman/](postman) and run the whole collection in order, or run it without Postman:

```powershell
docker compose --profile postman run --rm newman
```

## Pipeline

[.github/workflows/api-tests.yml](.github/workflows/api-tests.yml) runs on every push and pull request, every day at
05:00 UTC, and by hand for any branch of the API (Actions > API tests > Run workflow).

1. Checks out this suite and the API.
2. Builds both images and runs the suite, then the Postman collection.
3. Fails if anything failed.
4. Publishes `allure-report` and `test-results` as artifacts, and a summary on the run page, even after a failure.

### Protecting `main`

[protect-main.json](.github/rulesets/protect-main.json) is a GitHub ruleset. It allows changes to `main` only through
a pull request whose test check has passed, and blocks force pushes and deletion. The file does nothing by itself.
To switch it on: **Settings > Rules > Rulesets > New ruleset > Import a ruleset**, choose the file, then **Create**.

If the API moves to another repository, set the repository variable `API_REPOSITORY` to `owner/name`.

## Project layout

| Path | Contents |
|---|---|
| `src/test/java/.../tests` | The tests, one class per feature |
| `src/test/java/.../support` | Shared request settings, test data, contract checks |
| `src/test/resources/schemas` | JSON Schema for every response body |
| `src/test/resources/testdata` | Test data tables as CSV files |
| `postman/` | Postman collection and environment |
| `Dockerfile`, `docker/`, `docker-compose.yml` | The suite's image, the API's image, and how they run together |
