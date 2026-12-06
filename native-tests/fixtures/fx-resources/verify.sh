#!/usr/bin/env bash
set -euo pipefail

app=$(cd -- "$(dirname -- "$0")" && pwd)
if [[ $# != 1 ]]; then
    printf 'Usage: %s PACKAGED_FX_JAR\n' "$0" >&2
    exit 2
fi
library=$(realpath "$1")
target="$app/target"
archive="$target/fx-resources-1.jar"
binary="$target/app/fx-resources"

python3 - "$library" "$archive" <<'PY'
import json
import sys
import zipfile


with zipfile.ZipFile(sys.argv[1]) as library:
    # Validate that the runtime dependencies own their resources before cold-starting the image.
    for path in [
        "de/neitzel/fx/grid/filter/BuiltInFilterEditor.fxml",
        "de/neitzel/fx/grid/filter/filters.css",
        "de/neitzel/fx/view/data-grid.css",
        "de/neitzel/fx/docking/docking.css",
        "de/neitzel/fx/docking/Docking.properties",
        "de/neitzel/fx/theme/theme-base.css",
        "de/neitzel/fx/theme/dark.css",
        "NeitzelLib-fx_de.properties",
    ]:
        if not library.read(path):
            raise SystemExit(f"Empty packaged FX resource: {path}")
    metadata = json.loads(library.read("META-INF/native-image/de.neitzel.lib/fx/reachability-metadata.json"))
    if {"bundle": "de.neitzel.fx.docking.Docking"} not in metadata["resources"]:
        raise SystemExit("Packaged FX metadata lacks the docking resource bundle")

with zipfile.ZipFile(sys.argv[2]) as app:
    for path in [
        "ResourceContract_de_CH.properties",
        "ResourceContract_en.properties",
        "de/neitzel/lib/nativeresources/application.css",
    ]:
        if not app.read(path):
            raise SystemExit(f"Empty packaged application resource: {path}")
PY

run=$(mktemp -d "$target/resources-run.XXXXXXXX")
mkdir "$run/work"
printf 'Run directory: %s\n' "$run"
status=0
(cd "$run/work" &&
    timeout --kill-after=5s 45s sh "$app/../../run-with-xvfb.sh" "$binary" \
        -XX:MissingRegistrationReportingMode=Exit -Dprism.order=sw) \
    > "$run/stdout" 2> "$run/stderr" || status=$?
cat "$run/stdout"
cat "$run/stderr" >&2
if (( status != 0 )); then
    exit "$status"
fi
test "$(cat "$run/stdout")" = 'FX resource contract passed'
sha256sum "$library" "$archive" "$binary" | tee "$run/sha256"
printf '[native-test] PASS run=%s runtime=distribution case=FxResources\n' "${run##*/}"
