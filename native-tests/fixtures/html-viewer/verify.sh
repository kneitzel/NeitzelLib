#!/usr/bin/env bash
set -euo pipefail

app=$(cd -- "$(dirname -- "$0")" && pwd)
target="$app/target"
distribution="$target/app"
archive="$target/html-viewer-1.jar"
binary="$distribution/html-viewer"
fx_jar=$(tr ':' '\n' < "$target/runtime-classpath" | grep -E '/de/neitzel/lib/fx/[^/]+/fx-[^/]+\.jar$')
run=$(mktemp -d "$target/html-viewer-run.XXXXXXXX")
mkdir "$run/work"
printf 'Run directory: %s\n' "$run"
sha256sum "$archive" "$fx_jar" "$binary" "$distribution"/*.so | tee "$run/sha256"

for library in libjfxwebkit.so libjfxmedia.so libgstreamer-lite.so; do
    if [[ ! -s "$distribution/$library" ]]; then
        printf 'Missing shared library %s\n' "$distribution/$library" >&2
        exit 1
    fi
    LD_LIBRARY_PATH="$distribution" ldd "$distribution/$library" > "$run/$library.ldd"
    if grep -F 'not found' "$run/$library.ldd"; then
        printf 'Unresolved dependency of %s\n' "$library" >&2
        exit 1
    fi
done

run_check() {
    local name=$1 expected=$2 status=0
    shift 2
    (cd "$run/work" && timeout --kill-after=5s 45s env -u JAVA_HOME -u LD_LIBRARY_PATH "$@") \
        > "$run/$name.stdout" 2> "$run/$name.stderr" || status=$?
    cat "$run/$name.stdout"
    cat "$run/$name.stderr" >&2
    if (( status != 0 )); then
        return "$status"
    fi
    test "$(cat "$run/$name.stdout")" = "$expected"
}

run_check imageio 'WebP provider passed' env -u DISPLAY -u WAYLAND_DISPLAY "$binary" \
    -XX:MissingRegistrationReportingMode=Exit -Djava.awt.headless=true imageio
run_check web 'Saved HTML and WebP passed' sh "$app/../../run-with-xvfb.sh" "$binary" \
    -XX:MissingRegistrationReportingMode=Exit -Dprism.order=sw
printf '[native-test] PASS run=%s runtime=distribution case=SavedHtmlAndWebP\n' "${run##*/}"
