#!/usr/bin/env bash
set -euo pipefail

app=$(cd -- "$(dirname -- "$0")" && pwd)
target="$app/target"
archive="$target/local-grid-1.jar"
binary="$target/app/local-grid"

python3 - "$archive" <<'PY'
import json
import sys
import zipfile


with zipfile.ZipFile(sys.argv[1]) as app:
    metadata = json.loads(app.read(
        "META-INF/native-image/de.neitzel.lib/local-grid-bindings/reachability-metadata.json"
    ))
    accessors = {
        entry["type"]: {method["name"] for method in entry.get("methods", [])}
        for entry in metadata["reflection"]
    }
    for model, required in {
        "CatalogItem": {"id", "title", "department"},
        "StockItem": {"getId", "getTitle", "getCode", "getDepartment"},
    }.items():
        name = f"de.neitzel.lib.nativegrid.{model}"
        if not required <= accessors.get(name, set()):
            raise SystemExit(f"Generated DataGrid metadata lacks accessors for {name}")
PY

run=$(mktemp -d "$target/local-grid-run.XXXXXXXX")
mkdir "$run/save-work" "$run/restore-work"
printf 'Run directory: %s\n' "$run"
for action in save restore; do
    status=0
    (cd "$run/$action-work" &&
        timeout --kill-after=5s 45s sh "$app/../../run-with-xvfb.sh" "$binary" \
            -XX:MissingRegistrationReportingMode=Exit -Dprism.order=sw "$action" "$run/storage") \
        > "$run/$action.stdout" 2> "$run/$action.stderr" || status=$?
    cat "$run/$action.stdout"
    cat "$run/$action.stderr" >&2
    if (( status != 0 )); then
        exit "$status"
    fi
    test "$(cat "$run/$action.stdout")" = "Local DataGrid $action passed"
done
sha256sum "$archive" "$binary" | tee "$run/sha256"
printf '[native-test] PASS run=%s runtime=distribution case=LocalDataGrid\n' "${run##*/}"
