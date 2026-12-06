#!/usr/bin/env bash
set -euo pipefail

app=$(cd -- "$(dirname -- "$0")" && pwd)
target="$app/target"
archive="$target/product-grid-1.jar"
binary="$target/app/product-grid"
producer=$(realpath "${1:?Pass the packaged fx-example JAR}")

run=$(mktemp -d "$target/product-grid-run.XXXXXXXX")
mkdir "$run/save-work" "$run/restore-work"
printf 'Run directory: %s\n' "$run"
{
    sha256sum "$producer" "$archive" "$binary"
    tr ':' '\n' < "$target/runtime-classpath" | while IFS= read -r dependency || [[ -n "$dependency" ]]; do
        case ${dependency##*/} in
            fx-*.jar|h2-*.jar|data-grid-jdbc-*.jar) sha256sum "$dependency" ;;
        esac
    done
} | tee "$run/sha256"
ldd "$binary" | tee "$run/ldd.txt"
python3 - "$producer" "$archive" <<'PY'
import json
import sys
import zipfile


with zipfile.ZipFile(sys.argv[1]) as product, zipfile.ZipFile(sys.argv[2]) as app:
    namespace = "de/neitzel/fx/example/grid/"
    metadata = "META-INF/native-image/de.neitzel.lib/fx-example-h2-2.5.252/reachability-metadata.json"
    original_paths = {name for name in product.namelist() if name.startswith(namespace) and not name.endswith("/")}
    staged_paths = {name for name in app.namelist() if name.startswith(namespace) and not name.endswith("/")}
    if staged_paths != original_paths:
        raise SystemExit("Packaged grid class and resource paths differ from the producer")
    for entry in sorted(original_paths | {metadata}):
        if app.read(entry) != product.read(entry):
            raise SystemExit(f"Consumer does not carry the original {entry}")
    if b"Class-Path:" in app.read("META-INF/MANIFEST.MF"):
        raise SystemExit("Native consumer retained a desktop manifest classpath")
    generated = json.loads(app.read(
        "META-INF/native-image/reachability-generated/product-grid/reachability-metadata.json"
    ))
    entries = {item["type"] for item in generated["reflection"]}
    for kind in ("ProductRow", "PricePresetEditor"):
        if f"de.neitzel.fx.example.grid.{kind}" not in entries:
            raise SystemExit(f"No generated FXMLLoader registration for {kind}")
PY

for action in save restore; do
    status=0
    (cd "$run/$action-work" &&
        timeout --kill-after=5s 90s sh "$app/../../run-with-xvfb.sh" "$binary" \
            -XX:MissingRegistrationReportingMode=Exit -Dprism.order=sw "$action" "$run/setup.json") \
        > "$run/$action.stdout" 2> "$run/$action.stderr" || status=$?
    cat "$run/$action.stdout"
    cat "$run/$action.stderr" >&2
    if (( status != 0 )); then
        exit "$status"
    fi
    test "$(cat "$run/$action.stdout")" = "Product DataGrid $action passed"
done
printf '[native-test] PASS run=%s runtime=distribution case=ProductDataGridJdbc\n' "${run##*/}"
