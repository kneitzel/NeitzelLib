#!/usr/bin/env bash
set -euo pipefail

app=$(cd -- "$(dirname -- "$0")" && pwd)
target="$app/target"
archive="$target/desktop-tray-1.jar"
run=$(mktemp -d "$target/tray-macos-run.XXXXXXXX")
mkdir "$run/input" "$run/work"
printf 'Run directory: %s\n' "$run"
cp "$archive" "$run/input/"
python3 - "$target/runtime-classpath" "$run/input" <<'PY'
from pathlib import Path
import shutil
import sys

for entry in Path(sys.argv[1]).read_text(encoding="utf-8").strip().split(":"):
    shutil.copy2(entry, sys.argv[2])
PY

jdk=${JAVA_HOME:-$(/usr/libexec/java_home -v25)}
"$jdk/bin/jpackage" --type app-image --input "$run/input" --dest "$run" \
    --name NeitzelTrayQualification --main-jar desktop-tray-1.jar \
    --main-class de.neitzel.lib.nativetray.TrayContract \
    --mac-package-identifier de.neitzel.lib.trayqualification
swiftc "$app/quit-macos.swift" -o "$run/quit"
launcher="$run/NeitzelTrayQualification.app/Contents/MacOS/NeitzelTrayQualification"
shasum -a 256 "$archive" "$launcher" "$run/input"/fx-*.jar | tee "$run/sha256"

python3 - "$run" "$launcher" <<'PY'
from pathlib import Path
import subprocess
import sys
import time

run = Path(sys.argv[1])
output = run / "stdout"
error = run / "stderr"
with output.open("w") as out, error.open("w") as err:
    process = subprocess.Popen([sys.argv[2], "mac-quit"], cwd=run / "work", stdout=out, stderr=err)


def expect(expected):
    deadline = time.monotonic() + 10
    while time.monotonic() < deadline:
        if expected in output.read_text(encoding="utf-8").splitlines():
            return
        if process.poll() is not None:
            break
        time.sleep(0.1)
    raise RuntimeError(f"No {expected!r}; application status {process.poll()}")


try:
    expect("Mac Quit ready")
    subprocess.run([run / "quit", str(process.pid)], check=True, timeout=5)
    expect("Quit cancelled")
    subprocess.run([run / "quit", str(process.pid)], check=True, timeout=5)
    expect("Desktop tray mac-quit passed")
    if process.wait(timeout=5) != 0:
        raise RuntimeError("The tray consumer exited unsuccessfully")
finally:
    if process.poll() is None:
        process.kill()
        process.wait(timeout=5)
    print(output.read_text(encoding="utf-8"), end="")
    print(error.read_text(encoding="utf-8"), end="", file=sys.stderr)
PY

printf '[native-test] PASS run=%s runtime=jvm case=DesktopTray[mac-quit]\n' "${run##*/}"
