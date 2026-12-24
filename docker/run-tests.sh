#!/usr/bin/env bash
# Runs the suite, always builds the Allure report, then exits with the suite's own result.
set -uo pipefail

results=target/allure-results
mkdir -p "$results" /output
rm -rf /output/allure-report /output/allure-results /output/surefire-reports

mvn -B -o -ntp test -Dapi.baseUrl="$API_BASE_URL"
suite=$?

cat > "$results/environment.properties" <<EOF
API=$API_BASE_URL
API.commit=${API_COMMIT:-not recorded}
Suite.commit=${SUITE_COMMIT:-not recorded}
EOF

allure generate --config docker/allurerc.json --output /output/allure-report "$results"
report=$?

cp -r "$results" /output/allure-results
cp -r target/surefire-reports /output/surefire-reports
# Allure writes its files readable by root only. Let the pipeline upload them as a normal user.
chmod -R a+rX /output

[ "$suite" -ne 0 ] && exit "$suite"
exit "$report"
