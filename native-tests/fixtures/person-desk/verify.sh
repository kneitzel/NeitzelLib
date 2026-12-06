#!/usr/bin/env bash
set -euo pipefail

app=$(cd -- "$(dirname -- "$0")" && pwd)
target="$app/target"
archive="$target/person-desk-1.jar"
binary="$target/app/person-desk"

python3 - "$archive" "$target/desk-input" <<'PY'
import json
from pathlib import Path
import sys
import zipfile


view = "de/neitzel/fx/example/view/"
controller = "de.neitzel.fx.example.view.DeskController"
index = "META-INF/neitzel-injection/components"
di_metadata = "META-INF/native-image/de.neitzel.lib/fx-example-injection/reachability-metadata.json"
hebi_metadata = "META-INF/native-image/reachability-generated/person-desk/reachability-metadata.json"
bindings_metadata = "META-INF/native-image/de.neitzel.lib/person-desk-bindings/reachability-metadata.json"

with zipfile.ZipFile(sys.argv[1]) as archive:
    source_views = Path(sys.argv[2]) / view
    if not (source_views / "Desk.fxml").is_file():
        raise SystemExit("Packaged fx-example Desk.fxml is missing from the fixture input")
    for source in sorted(source_views.glob("*.fxml")):
        if archive.read(view + source.name) != source.read_bytes():
            raise SystemExit(f"Desk FXML changed during fixture packaging: {source.name}")
    candidates = archive.read(index).decode().splitlines()
    if not {controller, "de.neitzel.fx.example.view.AgeConverter",
            "de.neitzel.fx.example.view.VisitActions"} <= set(candidates):
        raise SystemExit("Packaged component index lacks the Desk controller or required services")
    di = json.loads(archive.read(di_metadata))
    if {entry["type"] for entry in di["reflection"]} != set(candidates):
        raise SystemExit("Packaged DI metadata and component index disagree")
    hebi = json.loads(archive.read(hebi_metadata))
    if not any(item.get("type") == controller for item in hebi["reflection"]):
        raise SystemExit("Packaged HEBI metadata lacks the Desk controller")
    bindings = json.loads(archive.read(bindings_metadata))
    if not any(item.get("type") == "de.neitzel.fx.example.model.Person" for item in bindings["reflection"]):
        raise SystemExit("Packaged Designer metadata lacks the Desk Model")
PY

run=$(mktemp -d "$target/desk-run.XXXXXXXX")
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
test "$(cat "$run/stdout")" = 'Person Desk DI contract passed'
sha256sum "$archive" "$binary" | tee "$run/sha256"
printf '[native-test] PASS run=%s runtime=distribution case=PersonDeskIndexedDi\n' "${run##*/}"
