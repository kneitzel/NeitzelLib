#!/usr/bin/env bash
set -euo pipefail

app=$(cd -- "$(dirname -- "$0")" && pwd)
target="$app/target"
archive="$target/jdbc-catalog-1.jar"
binary="$target/app/jdbc-catalog"

run=$(mktemp -d "$target/jdbc-catalog-run.XXXXXXXX")
mkdir "$run/work"
printf 'Run directory: %s\n' "$run"
sha256sum "$archive" "$binary" | tee "$run/sha256"
status=0
(cd "$run/work" &&
    timeout --kill-after=5s 45s "$binary" -XX:MissingRegistrationReportingMode=Exit) \
    > "$run/stdout" 2> "$run/stderr" || status=$?
cat "$run/stdout"
cat "$run/stderr" >&2
if (( status != 0 )); then
    exit "$status"
fi
test "$(cat "$run/stdout")" = 'H2 catalog contract passed'
jar --list --file "$archive" > "$run/jar-entries"
grep -Fxq 'META-INF/native-image/de.neitzel.lib/fx-example-h2-2.5.252/reachability-metadata.json' "$run/jar-entries"
printf '[native-test] PASS run=%s runtime=distribution case=JdbcCatalog\n' "${run##*/}"
