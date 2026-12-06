#!/usr/bin/env bash
set -euo pipefail

app=$(cd -- "$(dirname -- "$0")" && pwd)
target="$app/target"
archive="$target/fxml-bindings-app-1.jar"
model="$app/../fxml-bindings-model/target/fxml-bindings-model-1.jar"
binary="$target/app/fxml-bindings-app"

python3 - "$archive" "$model" <<'PY'
import json
import sys
import zipfile


def entry(archive, path, name):
    """Read one entry using the unique binary name within a packaged contribution."""
    metadata = json.loads(archive.read(path))
    return next(value for value in metadata["reflection"] if value.get("type") == name)


with zipfile.ZipFile(sys.argv[1]) as app, zipfile.ZipFile(sys.argv[2]) as model:
    if any(name.startswith(("META-INF/native-image/", "META-INF/neitzel-fx-designer/"))
           for name in model.namelist()):
        raise SystemExit("external Model/Record JAR unexpectedly supplies metadata")
    controller = entry(
        app, "META-INF/native-image/reachability-generated/fxml-bindings-app/reachability-metadata.json",
        "de.neitzel.lib.nativebindings.DeskController")
    if not controller.get("allDeclaredFields") or not controller.get("allDeclaredMethods"):
        raise SystemExit("HEBI metadata lacks the private controller fields or action")
    binding_metadata = "META-INF/native-image/de.neitzel.lib/fxml-bindings-app-bindings/reachability-metadata.json"
    entry(app, binding_metadata, "de.neitzel.lib.nativebindings.model.Person")
    included = "de/neitzel/lib/nativebindings/model/DependencyLabel.fxml"
    model.getinfo(included)
    if {"glob": included} not in json.loads(app.read(binding_metadata))["resources"]:
        raise SystemExit("Designer metadata lacks the dependency FXML resource")
    record = entry(app, binding_metadata, "de.neitzel.lib.nativebindings.model.ExternalRow")
    if not {"id", "title"} <= {method["name"] for method in record["methods"]}:
        raise SystemExit("Designer metadata lacks the external Record's accessors")
    entry(
        app,
        "META-INF/native-image/neitzel-viewmodels/de.neitzel.lib.nativebindings.generated/reachability-metadata.json",
        "de.neitzel.lib.nativebindings.generated.GeneratedNoteViewModel")
    provider = app.read("META-INF/services/de.neitzel.fx.view.ViewModelRegistry").decode().strip()
    if provider != "de.neitzel.lib.nativebindings.generated.GeneratedViewModelRegistry":
        raise SystemExit("generated ViewModel registry provider missing from application JAR")
PY

run=$(mktemp -d "$target/bindings-run.XXXXXXXX")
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
test "$(cat "$run/stdout")" = 'FXML binding contract passed'
sha256sum "$archive" "$model" "$binary" | tee "$run/sha256"
printf '[native-test] PASS run=%s runtime=distribution case=GeneratedFxmlBindings\n' "${run##*/}"
